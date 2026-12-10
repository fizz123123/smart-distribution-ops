<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'

import StatusTag from '@/components/StatusTag.vue'
import { unitLabel } from '@/config/companyItems'
import { ADJUSTMENT_REASON_LABELS, formatChange } from '@/config/inventory'
import { formatDateTime } from '@/utils/format'

// 庫存調整詳情對話框（只能看）：從商品的異動歷程點調整編號打開；父元件用 ref 呼叫 open(adjustment, companyItemId)。
// 列出整張調整的明細，料號連到那個商品的庫存頁；已被沖銷的明細標出更正單編號。
// 更正從異動歷程的「更正」開始（InventoryAdjustmentReverseDialog），這裡不放更正按鈕。
const props = defineProps({
  // 庫存清單的餘額列，用來把明細的商品 id 換成料號與品名
  balances: { type: Array, default: () => [] },
  units: { type: Array, default: () => [] },
})

const isOpen = ref(false)
const adjustment = shallowRef(null)
const currentItemId = ref(null)

const itemOf = (companyItemId) => props.balances.find((b) => b.companyItemId === companyItemId)

// 部分更正時，列出還沒更正的商品
const pendingItems = computed(() =>
  (adjustment.value?.lines ?? [])
    .filter((l) => !l.reversedByAdjustmentId)
    .map((l) => [itemOf(l.companyItemId)?.itemCode, itemOf(l.companyItemId)?.name].join(' ').trim())
    .filter(Boolean),
)

function openDialog(value, companyItemId = null) {
  adjustment.value = value
  currentItemId.value = companyItemId
  isOpen.value = true
}

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog v-model="isOpen" width="620px" append-to-body>
    <template #header>
      <h2 class="title">
        庫存調整
        <span class="mono code">{{ adjustment?.adjustmentNumber }}</span>
        <StatusTag v-if="adjustment" map="adjustment" :code="adjustment.status" />
      </h2>
    </template>

    <template v-if="adjustment">
      <dl class="pairs">
        <div>
          <dt>類型</dt>
          <dd>{{ ADJUSTMENT_REASON_LABELS[adjustment.reasonType] ?? adjustment.reasonType }}</dd>
        </div>
        <div>
          <dt>過帳時間</dt>
          <dd class="nums">{{ formatDateTime(adjustment.postedAt) }}</dd>
        </div>
        <div>
          <dt>說明</dt>
          <dd>{{ adjustment.description }}</dd>
        </div>
      </dl>

      <div class="table-wrap">
        <table class="table">
          <caption class="sr-only">
            調整的商品與數量
          </caption>
          <thead>
            <tr>
              <th scope="col">公司料號・品名</th>
              <th scope="col" class="text-right">數量變動</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="l in adjustment.lines"
              :key="l.id"
              :class="{ current: l.companyItemId === currentItemId }"
            >
              <td>
                <!-- 目前這個商品不用再連到自己 -->
                <span v-if="l.companyItemId === currentItemId" class="mono">{{
                  itemOf(l.companyItemId)?.itemCode ?? '—'
                }}</span>
                <RouterLink
                  v-else
                  class="mono item-link"
                  :to="{ name: 'inventoryItem', params: { id: l.companyItemId } }"
                  @click="isOpen = false"
                >
                  {{ itemOf(l.companyItemId)?.itemCode ?? '查看商品' }}
                </RouterLink>
                <span class="sub">{{ itemOf(l.companyItemId)?.name }}</span>
                <span v-if="l.reversedByAdjustmentNumber" class="note">
                  已由 <span class="mono">{{ l.reversedByAdjustmentNumber }}</span> 更正
                </span>
              </td>
              <td class="num">
                <span class="mono" :class="Number(l.quantityChangeBase) > 0 ? 'plus' : 'minus'">{{
                  formatChange(l.quantityChangeBase)
                }}</span>
                {{ unitLabel(units, itemOf(l.companyItemId)?.baseUnit) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <p v-if="adjustment.status === 'REVERSED'" class="note-text">
        此調整單已全部更正，數量已由更正單沖回。
      </p>
      <p v-else-if="adjustment.status === 'PARTIALLY_REVERSED'" class="note-text">
        部分明細已更正。尚未更正：{{
          pendingItems.join('、') || '—'
        }}，可至異動歷程點選「更正」繼續處理。
      </p>
    </template>

    <template #footer>
      <el-button @click="isOpen = false">關閉</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 700;
  color: var(--ink);
}

.title .code {
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.pairs {
  display: grid;
  gap: 10px;
  margin: 0 0 16px;
}

.pairs > div {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  align-items: baseline;
  gap: 12px;
}

.pairs dt {
  font-size: 12px;
  color: var(--ink-3);
}

.pairs dd {
  margin: 0;
  font-size: 14px;
  color: var(--ink);
  overflow-wrap: anywhere;
}

.nums {
  font-variant-numeric: tabular-nums;
}

.table-wrap {
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

/* 目前這個商品淡底色 */
.current td {
  background: var(--accent-soft);
}

.item-link {
  color: var(--accent);
  text-decoration: none;
}

.item-link:hover {
  text-decoration: underline;
}

.sub {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ink-3);
}

.note {
  display: block;
  font-size: 12px;
  color: var(--ink-3);
}

.plus {
  color: var(--success);
}

.minus {
  color: var(--danger);
}

.note-text {
  margin-top: 12px;
  font-size: 12.5px;
  color: var(--ink-3);
}
</style>
