<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { readyDeliveryOrder } from '@/api/deliveryOrders'
import AppIcon from '@/components/AppIcon.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { decimalsOf } from '@/config/salesOrders'

// 完成揀貨對話框（WH-03，倉管）。父元件用 ref 呼叫 open(deliveryOrder)，成功後收到 saved 事件。
// 後端規定每一行都要回報實際找到多少（沒找到填 0），0 ≤ 實際 ≤ 預計，至少一行大於 0（D-071）。
// 前端只檢查、不預填；少出的數量留在銷售單的預留裡。送出後後端依實際量產生三聯出貨單。
const props = defineProps({
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['saved'])

const isOpen = ref(false)
const deliveryOrder = shallowRef(null)
const quantities = reactive({}) // 出貨單明細 id → 實際量
const tried = ref(false)
const isSubmitting = ref(false)
const error = shallowRef(null)

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

const lines = computed(() => deliveryOrder.value?.lines ?? [])

function lineError(line) {
  const value = quantities[line.id]
  if (value === null || value === undefined) return '請填寫實際數量，未找到請填 0'
  if (Number(value) > Number(line.plannedQuantity)) {
    return `不得超過預計數量 ${formatFactor(line.plannedQuantity)} ${unitLabel(props.units, line.unit)}`
  }
  return ''
}

const shownError = (line) => (tried.value ? lineError(line) : '')
const allZero = computed(
  () => lines.value.length > 0 && lines.value.every((l) => Number(quantities[l.id] ?? 0) === 0),
)
const formError = computed(() =>
  tried.value && allZero.value && !lines.value.some(lineError)
    ? '至少需有一行數量大於 0；若全部不出貨，請作廢此出貨單'
    : '',
)

function openDialog(value) {
  deliveryOrder.value = value
  for (const key of Object.keys(quantities)) delete quantities[key]
  tried.value = false
  error.value = null
  isOpen.value = true
}

async function submit() {
  tried.value = true
  if (lines.value.some(lineError) || allZero.value) return

  isSubmitting.value = true
  error.value = null
  try {
    const saved = await readyDeliveryOrder(deliveryOrder.value.id, {
      lines: lines.value.map((l) => ({
        deliveryOrderLineId: l.id,
        actualQuantity: Number(quantities[l.id]),
      })),
      version: deliveryOrder.value.version,
    })
    isOpen.value = false
    emit('saved', saved)
  } catch (e) {
    error.value = e
  } finally {
    isSubmitting.value = false
  }
}

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog
    v-model="open"
    width="720px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        完成揀貨
        <span class="mono code">{{ deliveryOrder?.doNumber }}</span>
      </h2>
    </template>

    <p class="note" role="note">
      <AppIcon name="info" :size="15" />
      請填寫每一行實際揀貨的數量，未找到請填
      0。短少的數量將保留於銷售訂單的預留中，日後可再通知出貨。
    </p>

    <div class="table-wrap">
      <table class="table lines">
        <caption class="sr-only">
          每一行的實際出貨量
        </caption>
        <thead>
          <tr>
            <th scope="col">#</th>
            <th scope="col">公司料號・品名</th>
            <th scope="col">客戶料號</th>
            <th scope="col" class="num">預計</th>
            <th scope="col" class="num input-col">實際</th>
          </tr>
        </thead>
        <tbody>
          <template v-for="l in lines" :key="l.id">
            <tr :class="{ 'has-error': shownError(l) }">
              <td class="mono">{{ l.lineNo }}</td>
              <td>
                <span class="mono">{{ l.itemCode }}</span>
                <span class="sub">{{ l.itemName }}</span>
              </td>
              <td class="mono">{{ l.customerItemCode }}</td>
              <td class="num mono">
                {{ formatFactor(l.plannedQuantity) }} {{ unitLabel(units, l.unit) }}
              </td>
              <td class="num">
                <span class="qty">
                  <el-input-number
                    v-model="quantities[l.id]"
                    :min="0"
                    :precision="decimalsOf(units, l.unit)"
                    :controls="false"
                    :disabled="isSubmitting"
                    :class="{ invalid: shownError(l) }"
                    :aria-label="`第 ${l.lineNo} 行實際量`"
                  />
                  <span class="unit">{{ unitLabel(units, l.unit) }}</span>
                </span>
              </td>
            </tr>
            <tr v-if="shownError(l)" class="error-row">
              <td colspan="5" class="row-error" role="alert">{{ shownError(l) }}</td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>

    <p v-if="formError" class="field-error" role="alert">{{ formError }}</p>
    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="submit">完成揀貨</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.code {
  margin-left: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.note {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 14px;
  padding: 10px 14px;
  border-radius: var(--r-lg);
  background: rgba(105, 176, 172, 0.14);
  font-size: 14px;
  color: var(--ink-2);
}

.note .icon {
  flex: none;
}

.table-wrap {
  overflow-x: auto;
}

.lines .num {
  text-align: right;
  white-space: nowrap;
}

.lines .input-col {
  width: 170px;
}

.sub {
  margin-left: 8px;
  font-size: 13px;
  color: var(--ink-3);
}

.qty {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.qty .el-input-number {
  width: 110px;
}

.unit {
  min-width: 24px;
  font-size: 14px;
  text-align: left;
  color: var(--ink-2);
}

.invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.has-error td {
  border-bottom: 0;
}

.row-error {
  padding-top: 0 !important;
  font-size: 14px;
  text-align: right;
  color: var(--danger);
}

.field-error {
  margin-top: 8px;
  font-size: 14px;
  color: var(--danger);
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 14px;
}
</style>
