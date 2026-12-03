<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import PriceProgress from '@/components/customerItemMappings/PriceProgress.vue'
import { unitLabel } from '@/config/companyItems'
import { priceNote, priceText } from '@/config/customerItemMappings'
import { formatMoney } from '@/utils/format'

// 商品詳情 →「標準售價」：每個版本一列，排法和客戶料號的價格歷史一樣（單位、單價、狀態、進度、備註）。
// 資料由父元件查（GET /standard-prices?companyItemId=，依狀態排序），因為上方的待覆核卡片也要用。
// 撤銷的對話框也由父元件處理；這裡只在生效中的那一列放［撤銷］。
// 客戶沒有自己的價格時，訂單用這裡生效中的標準售價（後端 PriceLookupService）。
const props = defineProps({
  page: { type: Object, default: null },
  isLoading: { type: Boolean, default: false },
  error: { type: Object, default: null },
  units: { type: Array, default: () => [] },
  canAdd: { type: Boolean, default: false },
  addHint: { type: String, default: '' }, // 不能新增時的說明，例如商品還沒啟用
  canRevoke: { type: Boolean, default: false },
})

defineEmits(['add', 'reload', 'revoke'])

const prices = computed(() => props.page?.content ?? [])
const activePrices = computed(() => prices.value.filter((p) => p.status === 'ACTIVE'))
</script>

<template>
  <section class="card" aria-labelledby="standard-prices-title">
    <div class="card-head">
      <div class="title-group">
        <h3 id="standard-prices-title"><AppIcon name="tag" />標準售價</h3>
        <span class="head-note">
          目前生效：<b v-if="activePrices.length">{{
            activePrices.map((p) => priceText(p, units)).join('、')
          }}</b
          ><template v-else>尚未設定</template>（未稅）
        </span>
      </div>
      <button v-if="canAdd" type="button" class="btn btn-primary" @click="$emit('add')">
        <span class="lead"><AppIcon name="plus" :size="15" />新增價格</span>
      </button>
      <span v-else-if="addHint" class="head-note">{{ addHint }}</span>
    </div>

    <p v-if="error" class="state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="$emit('reload')">重新載入</button>
    </p>
    <div v-else class="table-wrap" :aria-busy="isLoading">
      <table class="table">
        <caption class="sr-only">
          標準售價歷史
        </caption>
        <colgroup>
          <!-- 欄寬同客戶料號的價格歷史 -->
          <col style="width: 13%" />
          <col style="width: 13%" />
          <col style="width: 13%" />
          <col style="width: 38%" />
          <col />
          <col style="width: 96px" />
        </colgroup>
        <thead>
          <tr>
            <th scope="col">計價單位</th>
            <th scope="col" class="price-cell">未稅單價</th>
            <th scope="col">狀態</th>
            <th scope="col">進度</th>
            <th scope="col">備註</th>
            <th scope="col"><span class="sr-only">操作</span></th>
          </tr>
        </thead>
        <tbody>
          <tr v-if="isLoading && !page">
            <td colspan="6" class="state">載入中…</td>
          </tr>
          <tr v-for="p in prices" :key="p.id">
            <td>{{ unitLabel(units, p.pricingUnit) }}</td>
            <td class="price-cell mono">{{ formatMoney(p.unitPriceExcludingTax) }}</td>
            <td><StatusTag map="price" :code="p.status" /></td>
            <td><PriceProgress :price="p" /></td>
            <td class="note-cell">{{ priceNote(p) || '—' }}</td>
            <td class="action-cell">
              <button
                v-if="p.status === 'ACTIVE' && canRevoke"
                type="button"
                class="btn-quiet sm"
                @click="$emit('revoke', p)"
              >
                撤銷<span class="sr-only">{{ priceText(p, units) }}</span>
              </button>
            </td>
          </tr>
          <tr v-if="!isLoading && page && !prices.length">
            <td colspan="6" class="state">還沒有任何標準售價</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<style scoped>
.title-group {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 14px;
}

.head-note {
  font-size: 12.5px;
  color: var(--ink-3);
}

.head-note b {
  color: var(--ink);
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}

.table .price-cell {
  text-align: center;
}

.action-cell {
  text-align: right;
  padding-right: 20px !important;
}

.btn-quiet.sm {
  padding: 4px 12px;
  border: 1px solid var(--line);
  font-size: 12.5px;
  color: var(--danger);
  white-space: nowrap;
}

.note-cell {
  font-size: 12.5px;
  color: var(--ink-3);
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
