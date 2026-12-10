<script setup>
import { computed, ref, shallowRef } from 'vue'

import { confirmReceivable } from '@/api/receivables'
import AppIcon from '@/components/AppIcon.vue'
import { paymentTermLabel } from '@/config/customers'
import { INVOICE_NUMBER_HINT, INVOICE_NUMBER_PATTERN } from '@/config/receivables'
import { formatDate, formatMoney, todayDate } from '@/utils/format'

// 確認應收對話框（FIN-01，財務）。父元件用 ref 呼叫 open(receivable)，成功後收到 saved 事件。
// 上面列出要核對的資料（都是後端的值），下面填外部系統開立的發票號碼與日期。
// 號碼格式、日期不能晚於今天同後端規則，前端先檢查；號碼重複由後端擋。
const emit = defineEmits(['saved'])

const isOpen = ref(false)
const receivable = shallowRef(null)
const invoiceNumber = ref('')
const invoiceDate = ref('')
const tried = ref(false) // 按過送出才檢查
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

// 日期選擇器擋掉今天以後的日期（比較的是 YYYY-MM-DD 字串）
const isFutureDate = (date) => {
  const value = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
  return value > todayDate()
}

const numberError = computed(() => {
  if (!tried.value) return ''
  if (!invoiceNumber.value.trim()) return '請填寫發票號碼'
  return INVOICE_NUMBER_PATTERN.test(invoiceNumber.value.trim()) ? '' : INVOICE_NUMBER_HINT
})
const dateError = computed(() => (tried.value && !invoiceDate.value ? '請選擇發票日期' : ''))

function openDialog(value) {
  receivable.value = value
  invoiceNumber.value = ''
  invoiceDate.value = todayDate()
  tried.value = false
  error.value = null
  isOpen.value = true
}

async function submit() {
  tried.value = true
  if (numberError.value || dateError.value) return

  isSubmitting.value = true
  error.value = null
  try {
    const saved = await confirmReceivable(receivable.value.id, {
      externalInvoiceNumber: invoiceNumber.value.trim(),
      externalInvoiceDate: invoiceDate.value,
      version: receivable.value.version,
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
    width="520px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        確認應收
        <span class="mono code">{{ receivable?.receivableNumber }}</span>
      </h2>
    </template>

    <dl v-if="receivable" class="facts">
      <div>
        <dt>客戶</dt>
        <dd>
          {{ receivable.customer.name }}
          <span class="mono sub">{{ receivable.customer.customerCode }}</span>
        </dd>
      </div>
      <div>
        <dt>出貨單</dt>
        <dd class="mono">{{ receivable.deliveryOrder.doNumber }}</dd>
      </div>
      <div>
        <dt>出貨日</dt>
        <dd class="mono">{{ formatDate(receivable.deliveryOrder.actualShipmentDate) }}</dd>
      </div>
      <div>
        <dt>含稅總額</dt>
        <dd>
          <span class="mono strong">{{ formatMoney(receivable.totalAmount) }}</span>
          <span class="mono sub"
            >未稅 {{ formatMoney(receivable.untaxedAmount) }} ＋ 稅額
            {{ formatMoney(receivable.taxAmount) }}</span
          >
        </dd>
      </div>
      <div>
        <dt>收款期限</dt>
        <dd>
          <span class="mono">{{ formatDate(receivable.dueDate) }}</span>
          <span class="sub">付款條件 {{ paymentTermLabel(receivable.paymentTerm) }}</span>
        </dd>
      </div>
    </dl>

    <div class="fields">
      <label class="field">
        <span class="label">發票號碼<span class="required" aria-hidden="true">*</span></span>
        <el-input
          :model-value="invoiceNumber"
          maxlength="10"
          placeholder="例如：AB12345678"
          :disabled="isSubmitting"
          :class="{ invalid: numberError }"
          class="mono number"
          aria-label="發票號碼"
          @update:model-value="invoiceNumber = $event.toUpperCase()"
        />
        <span v-if="numberError" class="field-error" role="alert">{{ numberError }}</span>
      </label>
      <label class="field">
        <span class="label">發票日期<span class="required" aria-hidden="true">*</span></span>
        <el-date-picker
          v-model="invoiceDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="選擇日期"
          :disabled="isSubmitting"
          :disabled-date="isFutureDate"
          :class="{ invalid: dateError }"
          aria-label="發票日期"
          class="date"
        />
        <span v-if="dateError" class="field-error" role="alert">{{ dateError }}</span>
      </label>
    </div>

    <p class="notice" role="note">
      <AppIcon name="info" :size="15" />確認後金額不再變動；發票資料日後僅財務主管可更正。
    </p>

    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="submit">確認應收</el-button>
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

/* 要核對的資料：灰底區塊 */
.facts {
  display: grid;
  gap: 6px;
  margin: 0 0 18px;
  padding: 12px 14px;
  border-radius: var(--r-lg);
  background: var(--subtle);
  font-size: 13.5px;
}

.facts > div {
  display: flex;
  gap: 12px;
}

.facts dt {
  flex: none;
  width: 64px;
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  color: var(--ink);
}

.strong {
  font-weight: 700;
}

.sub {
  margin-left: 6px;
  font-size: 12px;
  color: var(--ink-3);
}

.fields {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 12px 24px;
}

.field {
  display: grid;
  gap: 6px;
}

.label {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}

.required {
  margin-left: 2px;
  color: var(--danger);
}

.number {
  width: 200px;
}

.date {
  width: 180px;
}

.invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.field-error {
  max-width: 220px;
  font-size: 13px;
  line-height: 1.4;
  color: var(--danger);
}

.notice {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 16px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--ink-2);
}

.notice .icon {
  flex: none;
  margin-top: 2px;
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
