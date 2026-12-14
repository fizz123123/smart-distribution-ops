<script setup>
import { computed, ref } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { unitLabel } from '@/config/companyItems'
import { isRevocablePrice, priceNote, priceText } from '@/config/customerItemMappings'
import { priceDisplayState } from '@/utils/customerPriceDisplay'
import { formatDate, formatMoney } from '@/utils/format'

// 商品詳情 →「標準售價」。同一個元件有兩種用法，資料都由父元件查好傳進來（一次一頁）：
// - 預設：價格看板。用分頁籤分成生效價格、待生效、待覆核（生效與否由後端的 effectiveState 判斷），
//   放在父元件「標準售價｜核准紀錄」左右並排的左邊。
// - historyOnly：價格歷程。不分狀態列出所有版本，自己是一張卡片，可以收合。
// 撤銷的對話框由父元件處理；點時鐘圖示會發出 select(price)，父元件切到那筆價格的核准紀錄。
// 客戶沒有自己的價格時，訂單用這裡生效中的標準售價（後端 PriceLookupService）。
const props = defineProps({
  historyOnly: { type: Boolean, default: false },
  tab: { type: String, default: 'effective' }, // effective、upcoming、pending
  counts: { type: Object, default: () => ({}) }, // 各分頁籤的筆數 { effective, upcoming, pending }
  page: { type: Object, default: null }, // 後端的分頁結果
  currentPage: { type: Number, default: 1 },
  isLoading: { type: Boolean, default: false },
  isSubmitting: { type: Boolean, default: false },
  error: { type: Object, default: null },
  units: { type: Array, default: () => [] },
  canAdd: { type: Boolean, default: false },
  addHint: { type: String, default: '' }, // 不能新增時的說明，例如商品還沒啟用
  canRevoke: { type: Boolean, default: false },
})

const emit = defineEmits(['add', 'reload', 'revoke', 'update:tab', 'page', 'select'])

const TABS = [
  { key: 'effective', label: '生效價格', empty: '目前沒有生效的標準售價' },
  { key: 'upcoming', label: '待生效', empty: '目前沒有待生效的標準售價' },
  { key: 'pending', label: '待覆核', empty: '目前沒有待覆核的標準售價' },
]
const activeTab = computed({ get: () => props.tab, set: (value) => emit('update:tab', value) })
const prices = computed(() => props.page?.content ?? [])
const expanded = ref(true) // 價格歷程可以收合
const columnCount = computed(() => (props.historyOnly ? 10 : 5))
const emptyText = computed(() =>
  props.historyOnly ? '尚無任何標準售價' : TABS.find((t) => t.key === props.tab)?.empty,
)

// 價格歷程的生效日、截止日：駁回的申請沒有生效過，顯示「—」
const historyFrom = (p) => {
  if (p.status === 'REJECTED') return '—'
  if (p.effectiveFrom) return formatDate(p.effectiveFrom)
  return p.status === 'PENDING_REVIEW' ? '核准當日' : '—'
}
const historyTo = (p) => {
  if (p.status === 'REJECTED') return '—'
  return p.effectiveTo ? formatDate(p.effectiveTo) : '不限期'
}
</script>

<template>
  <section
    class="standard-prices"
    :class="historyOnly ? 'card price-history' : 'price-board'"
    :aria-labelledby="historyOnly ? 'standard-price-history-title' : 'standard-prices-title'"
  >
    <div class="panel-heading">
      <h3 v-if="historyOnly" id="standard-price-history-title">
        <button
          type="button"
          class="history-toggle"
          :aria-expanded="expanded"
          aria-controls="standard-price-history-body"
          @click="expanded = !expanded"
        >
          <AppIcon name="clock" />價格歷程
          <AppIcon name="chevron" :size="16" class="chev" :class="{ collapsed: !expanded }" />
        </button>
      </h3>
      <h3 v-else id="standard-prices-title">
        <AppIcon name="tag" />標準售價<span class="unit-note">未稅</span>
      </h3>

      <el-pagination
        v-if="historyOnly && expanded && page && !error"
        :current-page="currentPage"
        :page-size="page.size"
        :total="page.totalElements"
        :pager-count="5"
        layout="prev, pager, next"
        size="small"
        hide-on-single-page
        :disabled="isLoading"
        @current-change="$emit('page', $event)"
      />
      <button
        v-if="!historyOnly && canAdd"
        type="button"
        class="btn btn-primary"
        @click="$emit('add')"
      >
        <span class="lead"><AppIcon name="plus" :size="15" />新增價格</span>
      </button>
      <span v-else-if="!historyOnly && addHint" class="head-note">{{ addHint }}</span>
    </div>

    <el-tabs v-if="!historyOnly" v-model="activeTab">
      <el-tab-pane v-for="t in TABS" :key="t.key" :name="t.key">
        <template #label>
          {{ t.label
          }}<span v-if="counts[t.key] !== undefined" class="tab-count" :class="`price-${t.key}`">{{
            counts[t.key]
          }}</span>
        </template>
      </el-tab-pane>
    </el-tabs>

    <div
      v-show="!historyOnly || expanded"
      :id="historyOnly ? 'standard-price-history-body' : undefined"
      class="panel-scroll"
    >
      <p v-if="error" class="state error" role="alert">
        {{ error.message }}
        <button type="button" class="btn" @click="$emit('reload')">重新載入</button>
      </p>
      <div v-else class="table-wrap" :aria-busy="isLoading">
        <table class="table" :class="{ 'history-table': historyOnly }">
          <caption class="sr-only">
            標準售價：{{
              historyOnly ? '價格歷程' : TABS.find((t) => t.key === tab)?.label
            }}
          </caption>
          <thead>
            <tr>
              <th scope="col">計價單位</th>
              <th scope="col" class="amount">未稅單價</th>
              <template v-if="historyOnly">
                <th scope="col">狀態</th>
                <th scope="col">建立日</th>
                <th scope="col">覆核日</th>
                <th scope="col">生效日</th>
                <th scope="col">截止日</th>
                <th scope="col">撤銷日</th>
                <th scope="col">備註</th>
              </template>
              <template v-else>
                <th scope="col">生效日</th>
                <th scope="col">截止日</th>
              </template>
              <th scope="col" class="action-cell"><span class="sr-only">操作</span></th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="isLoading && !page">
              <td :colspan="columnCount" class="state loading-hint">載入中…</td>
            </tr>
            <tr v-for="p in prices" :key="p.id">
              <td>{{ unitLabel(units, p.pricingUnit) }}</td>
              <td class="amount mono">{{ formatMoney(p.unitPriceExcludingTax) }}</td>
              <template v-if="historyOnly">
                <td><StatusTag v-bind="priceDisplayState(p)" /></td>
                <td class="mono">{{ formatDate(p.createdAt) }}</td>
                <td class="mono">{{ formatDate(p.reviewedAt) }}</td>
                <td class="mono">{{ historyFrom(p) }}</td>
                <td class="mono">{{ historyTo(p) }}</td>
                <td class="mono">{{ formatDate(p.revokedAt) }}</td>
                <td class="note-cell">{{ priceNote(p) || '—' }}</td>
              </template>
              <template v-else>
                <td class="mono">{{ p.effectiveFrom || '核准當日' }}</td>
                <td class="mono">{{ p.effectiveTo || '不限期' }}</td>
              </template>
              <td class="action-cell">
                <div class="price-actions">
                  <button
                    v-if="isRevocablePrice(p) && canRevoke"
                    type="button"
                    class="btn-quiet sm"
                    :disabled="isSubmitting"
                    @click="$emit('revoke', p)"
                  >
                    撤銷<span class="sr-only">{{ priceText(p, units) }}</span>
                  </button>
                  <el-tooltip content="查看核准紀錄">
                    <button
                      type="button"
                      class="icon-btn"
                      :aria-label="`查看 ${priceText(p, units)} 的核准紀錄`"
                      @click="$emit('select', p)"
                    >
                      <AppIcon name="clock" :size="17" />
                    </button>
                  </el-tooltip>
                </div>
              </td>
            </tr>
            <tr v-if="page && !prices.length">
              <td :colspan="columnCount" class="state">{{ emptyText }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <el-pagination
      v-if="!historyOnly && page && !error"
      class="panel-pager"
      :current-page="currentPage"
      :page-size="page.size"
      :total="page.totalElements"
      :pager-count="5"
      layout="prev, pager, next"
      size="small"
      hide-on-single-page
      :disabled="isLoading"
      @current-change="$emit('page', $event)"
    />
  </section>
</template>

<style scoped>
.standard-prices {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.price-board {
  padding: 14px 20px 16px;
}

.price-history {
  padding: 10px 20px 14px;
}

.panel-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 36px;
}

.panel-heading h3 {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 700;
  color: var(--ink);
}

.panel-heading h3 .icon {
  color: var(--accent);
}

.panel-heading .btn {
  min-width: 0;
  justify-content: center;
}

/* 標題整個可以點，收合或展開價格歷程 */
.history-toggle {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 0;
  border: 0;
  background: none;
  font: inherit;
  color: inherit;
}

.history-toggle .chev {
  color: var(--ink-3);
  transform: rotate(180deg);
}

.history-toggle .chev.collapsed {
  transform: none;
}

.unit-note,
.head-note {
  font-size: 13.5px;
  font-weight: 400;
  color: var(--ink-3);
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.standard-prices :deep(.el-tabs__header) {
  margin-bottom: 8px;
}

/* 內容太多時在這一塊裡捲動，不把旁邊的核准紀錄撐高 */
.panel-scroll {
  flex: 1;
  min-height: 0;
  max-height: 340px;
  overflow: auto;
}

.price-history .panel-scroll {
  max-height: 480px;
}

.price-board .table {
  min-width: 460px;
}

.history-table {
  min-width: 1040px;
}

.table th {
  white-space: nowrap;
}

.table .amount {
  text-align: right;
}

.table td.amount {
  font-size: 16px;
  font-weight: 600;
  color: var(--ink);
}

.note-cell {
  font-size: 13.5px;
  color: var(--ink-3);
}

.action-cell {
  width: 112px;
}

.price-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.btn-quiet.sm {
  padding: 4px 12px;
  border: 1px solid var(--line);
  font-size: 13.5px;
  color: var(--danger);
  white-space: nowrap;
}

.panel-pager {
  justify-content: flex-end;
  padding-top: 8px;
}

.state {
  padding: 40px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}
</style>
