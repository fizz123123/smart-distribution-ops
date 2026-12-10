<script setup>
import { computed, ref, shallowRef } from 'vue'

import { reverseInventoryAdjustment } from '@/api/inventory'
import ReasonDialog from '@/components/ReasonDialog.vue'
import { unitLabel } from '@/config/companyItems'
import { formatChange } from '@/config/inventory'

// 更正庫存調整：從商品異動歷程的「更正」打開；父元件用 ref 呼叫 open(adjustment, companyItemId)。
// 列出這張調整的所有明細，勾要更正的（目前這個商品預設勾選），填原因後送出。
// 後端只沖銷勾選的明細，其他明細不受影響；部分明細更正後，調整變成「部分更正」，剩下的之後還能再更正。
// 已經被沖銷過的明細不能再勾（後端 INVENTORY_ADJUSTMENT_NOT_REVERSIBLE）。
const props = defineProps({
  // 庫存清單的餘額列，用來把明細的商品 id 換成料號與品名
  balances: { type: Array, default: () => [] },
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['reversed'])

const isOpen = ref(false)
const adjustment = shallowRef(null)
const currentItemId = ref(null)
const checked = ref([])
const isSubmitting = ref(false)
const error = shallowRef(null)

const itemOf = (companyItemId) => props.balances.find((b) => b.companyItemId === companyItemId)
// 目前這個商品排第一，其他依後端順序
const lines = computed(() => {
  const all = adjustment.value?.lines ?? []
  return [
    ...all.filter((l) => l.companyItemId === currentItemId.value),
    ...all.filter((l) => l.companyItemId !== currentItemId.value),
  ]
})

function open(value, companyItemId) {
  adjustment.value = value
  currentItemId.value = companyItemId
  const current = value.lines.find((l) => l.companyItemId === companyItemId)
  checked.value = current && !current.reversedByAdjustmentId ? [current.id] : []
  error.value = null
  isOpen.value = true
}

function toggle(lineId, on) {
  checked.value = on ? [...checked.value, lineId] : checked.value.filter((id) => id !== lineId)
}

async function confirm(reason) {
  isSubmitting.value = true
  error.value = null
  try {
    const created = await reverseInventoryAdjustment(adjustment.value.id, {
      lineIds: checked.value,
      reason,
      version: adjustment.value.version,
    })
    isOpen.value = false
    emit('reversed', adjustment.value, created)
  } catch (e) {
    error.value = e
  } finally {
    isSubmitting.value = false
  }
}

defineExpose({ open })
</script>

<template>
  <ReasonDialog
    v-model:open="isOpen"
    :title="`更正 ${adjustment?.adjustmentNumber ?? ''}`"
    description="請勾選要更正的商品。更正將新增一張數量相反的調整單，僅沖回勾選的商品；未勾選的商品日後仍可更正。"
    confirm-label="確認更正"
    placeholder="請說明更正原因，例如：數量登錄錯誤"
    danger
    :maxlength="400"
    :is-submitting="isSubmitting"
    :error="error"
    :confirm-disabled="!checked.length"
    width="620px"
    @confirm="confirm"
  >
    <div class="table-wrap">
      <table class="table">
        <caption class="sr-only">
          要更正的商品
        </caption>
        <thead>
          <tr>
            <th scope="col" class="check"><span class="sr-only">更正</span></th>
            <th scope="col">公司料號・品名</th>
            <th scope="col" class="text-right">數量變動</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="l in lines"
            :key="l.id"
            :class="{ current: l.companyItemId === currentItemId, done: l.reversedByAdjustmentId }"
          >
            <td class="check">
              <el-checkbox
                :model-value="checked.includes(l.id)"
                :disabled="Boolean(l.reversedByAdjustmentId) || isSubmitting"
                :aria-label="`更正 ${itemOf(l.companyItemId)?.itemCode ?? ''}`"
                @update:model-value="toggle(l.id, $event)"
              />
            </td>
            <td>
              <span class="mono">{{ itemOf(l.companyItemId)?.itemCode ?? '—' }}</span>
              <span class="sub">{{ itemOf(l.companyItemId)?.name }}</span>
              <span v-if="l.reversedByAdjustmentNumber" class="note">
                已由 <span class="mono">{{ l.reversedByAdjustmentNumber }}</span> 更正
              </span>
            </td>
            <td class="num">
              <span class="mono">{{ formatChange(l.quantityChangeBase) }}</span>
              {{ unitLabel(units, itemOf(l.companyItemId)?.baseUnit) }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </ReasonDialog>
</template>

<style scoped>
.table-wrap {
  margin-bottom: 14px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

.check {
  width: 40px;
}

/* 目前這個商品淡底色，看得出是從哪個商品來的 */
.current td {
  background: var(--accent-soft);
}

.done td {
  color: var(--ink-3);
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
</style>
