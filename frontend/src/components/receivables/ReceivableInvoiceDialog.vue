<script setup>
import { computed, ref, shallowRef } from 'vue'

import { correctExternalInvoice } from '@/api/receivables'
import { INVOICE_NUMBER_HINT, INVOICE_NUMBER_PATTERN } from '@/config/receivables'
import { formatDate, todayDate } from '@/utils/format'

// 更正發票對話框（FIN-01，財務主管）。父元件用 ref 呼叫 open(receivable)，成功後收到 saved 事件。
// 只能改發票號碼與日期（後端規則），預先帶入目前的值；要填原因，號碼和日期都沒改時不送出。
const emit = defineEmits(['saved'])

const isOpen = ref(false)
const receivable = shallowRef(null)
const invoiceNumber = ref('')
const invoiceDate = ref('')
const reason = ref('')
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

const current = computed(() => receivable.value?.externalInvoice ?? {})
const unchanged = computed(
  () =>
    invoiceNumber.value.trim() === current.value.number && invoiceDate.value === current.value.date,
)

const numberError = computed(() => {
  if (!tried.value) return ''
  if (!invoiceNumber.value.trim()) return '請填寫發票號碼'
  return INVOICE_NUMBER_PATTERN.test(invoiceNumber.value.trim()) ? '' : INVOICE_NUMBER_HINT
})
const dateError = computed(() => (tried.value && !invoiceDate.value ? '請選擇發票日期' : ''))
const reasonError = computed(() => (tried.value && !reason.value.trim() ? '請填寫更正原因' : ''))
const formError = computed(() => (tried.value && unchanged.value ? '尚未修改任何內容' : ''))

function openDialog(value) {
  receivable.value = value
  invoiceNumber.value = value.externalInvoice?.number ?? ''
  invoiceDate.value = value.externalInvoice?.date ?? ''
  reason.value = ''
  tried.value = false
  error.value = null
  isOpen.value = true
}

async function submit() {
  tried.value = true
  if (numberError.value || dateError.value || reasonError.value || formError.value) return

  isSubmitting.value = true
  error.value = null
  try {
    const saved = await correctExternalInvoice(receivable.value.id, {
      externalInvoiceNumber: invoiceNumber.value.trim(),
      externalInvoiceDate: invoiceDate.value,
      reason: reason.value.trim(),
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
        更正發票
        <span class="mono code">{{ receivable?.receivableNumber }}</span>
      </h2>
    </template>

    <dl class="facts">
      <div>
        <dt>目前號碼</dt>
        <dd class="mono">{{ current.number ?? '—' }}</dd>
      </div>
      <div>
        <dt>目前日期</dt>
        <dd class="mono">{{ formatDate(current.date) }}</dd>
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

    <label class="field reason">
      <span class="label">更正原因<span class="required" aria-hidden="true">*</span></span>
      <el-input
        v-model="reason"
        type="textarea"
        :rows="3"
        maxlength="500"
        show-word-limit
        :disabled="isSubmitting"
        :class="{ invalid: reasonError }"
        placeholder="例如：發票號碼輸入錯誤"
      />
      <span v-if="reasonError" class="field-error" role="alert">{{ reasonError }}</span>
    </label>

    <p v-if="formError" class="error" role="alert">{{ formError }}</p>
    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="submit">確認更正</el-button>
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

.facts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 32px;
  margin: 0 0 18px;
  padding: 12px 14px;
  border-radius: var(--r-lg);
  background: var(--subtle);
  font-size: 14.5px;
}

.facts > div {
  display: flex;
  gap: 12px;
}

.facts dt {
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  font-weight: 600;
  color: var(--ink);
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

.reason {
  margin-top: 16px;
}

.label {
  font-size: 14px;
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

.invalid :deep(.el-input__wrapper),
.invalid :deep(.el-textarea__inner) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.field-error {
  max-width: 220px;
  font-size: 14px;
  line-height: 1.4;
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
