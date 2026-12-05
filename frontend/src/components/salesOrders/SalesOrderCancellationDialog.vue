<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import {
  createSalesOrderCancellation,
  submitSalesOrderCancellation,
  updateSalesOrderCancellation,
  withdrawSalesOrderCancellation,
} from '@/api/salesOrderCancellations'
import AppIcon from '@/components/AppIcon.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { decimalsOf } from '@/config/salesOrders'

// 申請餘量取消對話框（SAL-03）。可以只取消部分：要取消的明細自己填數量（訂購單位），不填的不取消；父元件用 ref 呼叫 open()。
// 後端沒有提供「可取消量」，前端不自己算：只列出後端給的已出貨、排定出貨、已取消給使用者參考，
// 填太多由後端擋下並回覆上限（後端訊息的上限是庫存基準單位）。
// 送出＝建立＋送審（兩支 API）。後端把已退回算成未完成的申請，所以重新申請時先撤回舊的那筆；
// 上次送審失敗留下的草稿則更新同一筆再送審。
const props = defineProps({
  order: { type: Object, default: null },
  units: { type: Array, default: () => [] },
  cancellations: { type: Array, default: () => [] },
})

const emit = defineEmits(['saved', 'changed'])

const isOpen = ref(false)
const formRef = ref(null)
const form = reactive({ reason: '' })
const quantities = reactive({}) // 明細 id → 本次取消數量（訂購單位）
const linesTouched = ref(false) // 按過送出才檢查有沒有填數量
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

const rules = {
  reason: [
    { required: true, whitespace: true, message: '請填寫取消原因', trigger: ['blur', 'change'] },
  ],
}

const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

const statusOf = (status) => props.cancellations.find((c) => c.status === status)

const lines = computed(() => props.order?.lines ?? [])
const filledLines = computed(() => lines.value.filter((l) => Number(quantities[l.id]) > 0))
const linesMissing = computed(() => linesTouched.value && !filledLines.value.length)

// 上次送審失敗留下的草稿：帶回原因與數量
function openDialog() {
  const draft = statusOf('DRAFT')
  form.reason = draft?.reason ?? ''
  for (const key of Object.keys(quantities)) delete quantities[key]
  for (const l of draft?.lines ?? []) quantities[l.salesOrderLineId] = Number(l.quantity)
  linesTouched.value = false
  error.value = null
  isOpen.value = true
}

const payload = () => ({
  reason: form.reason.trim(),
  lines: filledLines.value.map((l) => ({ salesOrderLineId: l.id, quantity: quantities[l.id] })),
})

// 建立或更新，回傳準備送審的申請
async function saveRequest() {
  const draft = statusOf('DRAFT')
  if (draft) {
    return updateSalesOrderCancellation(draft.id, { ...payload(), version: draft.version })
  }
  const returned = statusOf('RETURNED')
  if (returned) {
    await withdrawSalesOrderCancellation(returned.id, { version: returned.version })
    // 舊申請已撤回；就算接下來建立失敗，重新取回清單後再按一次也不會出錯
    emit('changed')
  }
  return createSalesOrderCancellation(props.order.id, payload())
}

async function submit() {
  linesTouched.value = true
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false || !filledLines.value.length) return

  isSubmitting.value = true
  error.value = null
  let saved
  try {
    saved = await saveRequest()
  } catch (e) {
    error.value = e
    isSubmitting.value = false
    return
  }

  // 已經存好了；送審失敗時不留在對話框，避免再按一次又重複處理
  let submitFailure = null
  try {
    saved = await submitSalesOrderCancellation(saved.id, { version: saved.version })
  } catch (e) {
    submitFailure = e
  }
  isSubmitting.value = false
  isOpen.value = false
  emit('saved', saved, { submitFailure })
}

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog
    v-model="open"
    width="820px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        申請餘量取消
        <span class="mono code">{{ order?.soNumber }}</span>
      </h2>
    </template>

    <p class="note" role="note">
      <AppIcon name="info" :size="15" />
      填寫要取消的數量，不取消的明細留空。已排定出貨的數量不能取消。
    </p>

    <div class="table-wrap">
      <table class="table lines">
        <caption class="sr-only">
          本次取消的數量
        </caption>
        <thead>
          <tr>
            <th scope="col">#</th>
            <th scope="col">客戶料號</th>
            <th scope="col" class="num">訂購</th>
            <th scope="col" class="num">已出貨</th>
            <th scope="col" class="num">排定出貨</th>
            <th scope="col" class="num">已取消</th>
            <th scope="col" class="num input-col">本次取消</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="l in lines" :key="l.id">
            <td class="mono">{{ l.lineNo }}</td>
            <td class="mono">{{ l.customerItemCode }}</td>
            <!-- 訂購單位和庫存基準單位不同時，下面多一行後端換算好的基準數量，方便和右邊三欄對照 -->
            <td class="num mono">
              {{ formatFactor(l.quantity) }} {{ unitLabel(units, l.unit) }}
              <span v-if="l.unit !== l.baseUnit" class="base-qty">
                （{{ formatFactor(l.baseQty) }} {{ unitLabel(units, l.baseUnit) }}）
              </span>
            </td>
            <td class="num mono" :class="{ 'qty-zero': !Number(l.supply?.shippedQty) }">
              {{ formatFactor(l.supply?.shippedQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <td class="num mono" :class="{ 'qty-zero': !Number(l.supply?.deliveringQty) }">
              {{ formatFactor(l.supply?.deliveringQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <td class="num mono" :class="{ 'qty-zero': !Number(l.supply?.cancelledQty) }">
              {{ formatFactor(l.supply?.cancelledQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <td class="num">
              <span class="qty">
                <el-input-number
                  v-model="quantities[l.id]"
                  :min="0"
                  :precision="decimalsOf(units, l.unit)"
                  :controls="false"
                  :disabled="isSubmitting"
                  :class="{ invalid: linesMissing }"
                  :aria-label="`第 ${l.lineNo} 行取消數量`"
                />
                <span class="unit">{{ unitLabel(units, l.unit) }}</span>
              </span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p class="hint">已出貨、排定出貨、已取消為庫存基準單位；本次取消以訂購單位填寫。</p>
    <p v-if="linesMissing" class="field-error" role="alert">請至少填一行取消數量</p>

    <el-form
      ref="formRef"
      class="form"
      :model="form"
      :rules="rules"
      label-position="top"
      require-asterisk-position="left"
    >
      <el-form-item label="原因" prop="reason" :error="fieldErrorOf('reason')">
        <el-input
          v-model="form.reason"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          placeholder="例如：客戶不需要剩餘數量"
        />
      </el-form-item>
    </el-form>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="submit">送出申請</el-button>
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
  font-size: 13px;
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
  font-size: 13px;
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

/* 是 0 的數量用淡色；訂購數量下面的基準數量是小字 */
.lines .qty-zero {
  color: var(--ink-muted);
}

.base-qty {
  display: block;
  font-size: 12px;
  color: var(--ink-3);
}

.lines .input-col {
  width: 170px;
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
  font-size: 13px;
  text-align: left;
  color: var(--ink-2);
}

.invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--ink-3);
}

.field-error {
  margin-top: 4px;
  font-size: 12px;
  color: var(--danger);
}

.form {
  margin-top: 16px;
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 13px;
}
</style>
