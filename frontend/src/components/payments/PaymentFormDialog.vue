<script setup>
import { computed, ref, shallowRef } from 'vue'

import { confirmPayment } from '@/api/payments'
import { fetchOpenReceivables } from '@/api/receivables'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { paymentMethodLabel, paymentMethodOptions } from '@/config/payments'
import { DUE_TONES } from '@/config/receivables'
import { formatDate, formatMoney, todayDate } from '@/utils/format'

// 登錄收款對話框（FIN-02，財務）。父元件用 ref 呼叫 open()，成功後收到 saved 事件。
// 做法參考一般收款單：先選客戶，列出這位客戶還沒收清的應收（後端依到期日排序），
// 勾選欲沖銷的應收帳款；勾選時「本次沖銷」帶入後端的未收餘額，部分收款再自己改。
// 收款金額由財務照實際收到的錢填寫，不自動帶入。下方顯示已分配加總和收款金額是否相符
// （前端加總，使用者同意的例外）；每筆不超過未收餘額、加總等於收款金額，後端仍會再驗證。
// 收款建立即確認、不能修改，所以分兩步：先填寫，再確認一次才送出。
const props = defineProps({
  customers: { type: Array, default: () => [] }, // 啟用與停用的客戶
})

const emit = defineEmits(['saved'])

const MAX_ALLOCATIONS = 100 // 後端一張收款單最多核銷 100 筆應收

const isOpen = ref(false)
const clientRequestId = ref('')
const customerId = ref(null)
const receivedDate = ref('')
const method = ref('')
const referenceNumber = ref('')
const amount = ref(undefined)
const rows = ref([]) // { receivable, checked, allocated }
const isLoadingRows = ref(false)
const rowsError = shallowRef(null)
const step = ref('edit')
const tried = ref(false) // 按過下一步才檢查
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

const customer = computed(() => props.customers.find((c) => c.id === customerId.value))
const picked = computed(() => rows.value.filter((row) => row.checked))

// 金額都是整數元，直接相加不會有小數誤差
const allocatedTotal = computed(() =>
  picked.value.reduce((sum, row) => sum + Number(row.allocated ?? 0), 0),
)
const hasAmount = computed(() => Number(amount.value) > 0)
const difference = computed(() => Number(amount.value ?? 0) - allocatedTotal.value)
const isBalanced = computed(() => hasAmount.value && difference.value === 0)

function rowError(row) {
  if (!row.checked) return ''
  if (!(Number(row.allocated) > 0)) return '請填寫本次沖銷金額'
  if (Number(row.allocated) > Number(row.receivable.balance)) return '超過未收餘額'
  return ''
}

const shownRowError = (row) => (tried.value ? rowError(row) : '')

const fieldErrors = computed(() => {
  if (!tried.value) return {}
  return {
    customer: customerId.value ? '' : '請選擇客戶',
    receivedDate: receivedDate.value ? '' : '請選擇收款日',
    method: method.value ? '' : '請選擇收款方式',
    amount: hasAmount.value ? '' : '請填寫收款金額',
  }
})

const formError = computed(() => {
  if (!tried.value || !customerId.value) return ''
  if (!picked.value.length) return '請至少勾選一筆欲沖銷的應收帳款'
  if (picked.value.length > MAX_ALLOCATIONS)
    return `每張收款單最多可沖銷 ${MAX_ALLOCATIONS} 筆應收帳款`
  if (hasAmount.value && !isBalanced.value && !picked.value.some(rowError)) {
    return '沖銷金額合計須等於收款金額'
  }
  return ''
})

// 換客戶就清空勾選，重新載入這位客戶的應收；較慢回來的舊請求不覆蓋新的
let loadToken = 0
async function changeCustomer(id) {
  customerId.value = id
  rows.value = []
  rowsError.value = null
  if (!id) return
  const token = ++loadToken
  isLoadingRows.value = true
  try {
    const list = await fetchOpenReceivables(id)
    if (token !== loadToken) return
    rows.value = list.map((receivable) => ({ receivable, checked: false, allocated: undefined }))
  } catch (e) {
    if (token === loadToken) rowsError.value = e
  } finally {
    if (token === loadToken) isLoadingRows.value = false
  }
}

// 勾選時帶入後端的未收餘額，取消勾選就清掉
function toggleRow(row, checked) {
  row.checked = checked
  row.allocated = checked ? Number(row.receivable.balance) : undefined
}

function openDialog() {
  clientRequestId.value = crypto.randomUUID()
  customerId.value = null
  receivedDate.value = todayDate()
  method.value = ''
  referenceNumber.value = ''
  amount.value = undefined
  rows.value = []
  rowsError.value = null
  step.value = 'edit'
  tried.value = false
  error.value = null
  isOpen.value = true
}

function goReview() {
  tried.value = true
  const hasFieldError = Object.values(fieldErrors.value).some(Boolean)
  if (hasFieldError || formError.value || picked.value.some(rowError)) return
  error.value = null
  step.value = 'review'
}

async function submit() {
  isSubmitting.value = true
  error.value = null
  try {
    const saved = await confirmPayment({
      clientRequestId: clientRequestId.value,
      customerId: customerId.value,
      receivedDate: receivedDate.value,
      amount: Number(amount.value),
      method: method.value,
      referenceNumber: referenceNumber.value.trim() || null,
      allocations: picked.value.map((row) => ({
        receivableId: row.receivable.id,
        allocatedAmount: Number(row.allocated),
      })),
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
    width="980px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">{{ step === 'edit' ? '登錄收款' : '確認登錄收款' }}</h2>
      <p v-if="step === 'edit'" class="lead">
        請先選擇客戶，再勾選欲沖銷的應收帳款。勾選後將帶入未收餘額；若為部分收款，請修改本次沖銷金額。
      </p>
      <p v-else class="lead">請確認以下內容。</p>
    </template>

    <!-- 第一步：收款資料與要沖銷的應收 -->
    <template v-if="step === 'edit'">
      <div class="fields">
        <label class="field wide">
          <span class="label">客戶<span class="required" aria-hidden="true">*</span></span>
          <el-select
            :model-value="customerId"
            filterable
            placeholder="搜尋客戶編號或名稱"
            :disabled="isSubmitting"
            :class="{ invalid: fieldErrors.customer }"
            aria-label="客戶"
            @update:model-value="changeCustomer"
          >
            <el-option
              v-for="c in customers"
              :key="c.id"
              :label="`${c.customerCode} ${c.name}${c.status === 'INACTIVE' ? '（停用）' : ''}`"
              :value="c.id"
            />
          </el-select>
          <span v-if="fieldErrors.customer" class="field-error" role="alert">{{
            fieldErrors.customer
          }}</span>
        </label>
        <label class="field">
          <span class="label">收款日<span class="required" aria-hidden="true">*</span></span>
          <el-date-picker
            v-model="receivedDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="選擇日期"
            :disabled="isSubmitting"
            :disabled-date="isFutureDate"
            :class="{ invalid: fieldErrors.receivedDate }"
            aria-label="收款日"
            class="date"
          />
          <span v-if="fieldErrors.receivedDate" class="field-error" role="alert">{{
            fieldErrors.receivedDate
          }}</span>
        </label>
        <label class="field">
          <span class="label">收款方式<span class="required" aria-hidden="true">*</span></span>
          <el-select
            v-model="method"
            placeholder="選擇"
            :disabled="isSubmitting"
            :class="{ invalid: fieldErrors.method }"
            aria-label="收款方式"
            class="method"
          >
            <el-option
              v-for="o in paymentMethodOptions"
              :key="o.value"
              :label="o.label"
              :value="o.value"
            />
          </el-select>
          <span v-if="fieldErrors.method" class="field-error" role="alert">{{
            fieldErrors.method
          }}</span>
        </label>
        <label class="field">
          <span class="label">參考號碼<span class="opt">選填</span></span>
          <el-input
            v-model="referenceNumber"
            maxlength="50"
            placeholder="匯款帳號末碼、支票號碼"
            :disabled="isSubmitting"
            class="reference"
          />
        </label>
        <label class="field">
          <span class="label">收款金額<span class="required" aria-hidden="true">*</span></span>
          <el-input-number
            v-model="amount"
            :min="1"
            :precision="0"
            :controls="false"
            :disabled="isSubmitting"
            :class="{ invalid: fieldErrors.amount }"
            placeholder="實際收款金額"
            aria-label="收款金額"
            class="amount"
          />
          <span v-if="fieldErrors.amount" class="field-error" role="alert">{{
            fieldErrors.amount
          }}</span>
        </label>
      </div>

      <div class="table-wrap">
        <table class="table entry">
          <caption class="sr-only">
            勾選欲沖銷的應收帳款
          </caption>
          <thead>
            <tr>
              <th scope="col" class="w-check"><span class="sr-only">選取</span></th>
              <th scope="col">應收編號</th>
              <th scope="col">發票號碼</th>
              <th scope="col">收款期限</th>
              <th scope="col" class="text-right">含稅總額</th>
              <th scope="col" class="text-right">已收</th>
              <th scope="col" class="text-right">未收餘額</th>
              <th scope="col" class="w-input">本次沖銷</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="!customerId">
              <td colspan="8" class="state">請先選擇客戶，系統將列出未收的應收帳款</td>
            </tr>
            <tr v-else-if="isLoadingRows">
              <td colspan="8" class="state loading-hint">載入中…</td>
            </tr>
            <tr v-else-if="rowsError">
              <td colspan="8" class="state error">
                {{ rowsError.message }}
                <button type="button" class="btn" @click="changeCustomer(customerId)">
                  重新載入
                </button>
              </td>
            </tr>
            <tr v-else-if="!rows.length">
              <td colspan="8" class="state">
                此客戶沒有未收的應收帳款；待確認的應收帳款須經財務確認後才能收款。
              </td>
            </tr>
            <template v-else>
              <tr v-for="row in rows" :key="row.receivable.id" :class="{ picked: row.checked }">
                <td>
                  <el-checkbox
                    :model-value="row.checked"
                    :disabled="isSubmitting"
                    :aria-label="`沖銷 ${row.receivable.receivableNumber}`"
                    @update:model-value="toggleRow(row, $event)"
                  />
                </td>
                <td class="mono">{{ row.receivable.receivableNumber }}</td>
                <td class="mono">{{ row.receivable.externalInvoiceNumber ?? '—' }}</td>
                <td>
                  <span class="mono" :class="DUE_TONES[row.receivable.dueStatus]">{{
                    formatDate(row.receivable.dueDate)
                  }}</span>
                  <StatusTag
                    v-if="row.receivable.dueStatus"
                    map="flag"
                    :code="row.receivable.dueStatus"
                    class="due-tag"
                  />
                </td>
                <td class="num mono">{{ formatMoney(row.receivable.totalAmount) }}</td>
                <td class="num mono">{{ formatMoney(row.receivable.paidAmount) }}</td>
                <td class="num mono balance">{{ formatMoney(row.receivable.balance) }}</td>
                <td>
                  <el-input-number
                    v-model="row.allocated"
                    :min="0"
                    :precision="0"
                    :controls="false"
                    :disabled="!row.checked || isSubmitting"
                    :class="{ invalid: shownRowError(row) }"
                    :aria-label="`${row.receivable.receivableNumber} 本次沖銷`"
                    class="allocated"
                  />
                  <p v-if="shownRowError(row)" class="row-error" role="alert">
                    {{ shownRowError(row) }}
                  </p>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <!-- 已分配加總與收款金額是否相符 -->
      <div class="totals" :class="{ ok: isBalanced, off: hasAmount && !isBalanced }">
        <span
          >已分配 <b class="mono">{{ formatMoney(allocatedTotal) }}</b></span
        >
        <span class="slash" aria-hidden="true">／</span>
        <span
          >收款金額 <b class="mono">{{ hasAmount ? formatMoney(amount) : '—' }}</b></span
        >
        <span v-if="isBalanced" class="match">✓ 相符</span>
        <span v-else-if="hasAmount" class="match">
          ✗ 差 <span class="mono">{{ formatMoney(Math.abs(difference)) }}</span>
        </span>
      </div>
    </template>

    <!-- 第二步：原樣列出要登錄的內容 -->
    <template v-else>
      <dl class="facts">
        <div>
          <dt>客戶</dt>
          <dd>
            {{ customer?.name }} <span class="mono sub">{{ customer?.customerCode }}</span>
          </dd>
        </div>
        <div>
          <dt>收款日</dt>
          <dd class="mono">{{ formatDate(receivedDate) }}</dd>
        </div>
        <div>
          <dt>收款方式</dt>
          <dd>{{ paymentMethodLabel(method) }}</dd>
        </div>
        <div>
          <dt>參考號碼</dt>
          <dd class="mono">{{ referenceNumber.trim() || '—' }}</dd>
        </div>
        <div>
          <dt>收款金額</dt>
          <dd class="mono strong">{{ formatMoney(amount) }}</dd>
        </div>
      </dl>

      <div class="table-wrap">
        <table class="table review">
          <caption class="sr-only">
            本次沖銷的應收帳款
          </caption>
          <thead>
            <tr>
              <th scope="col">應收編號</th>
              <th scope="col">發票號碼</th>
              <th scope="col">收款期限</th>
              <th scope="col" class="text-right">未收餘額</th>
              <th scope="col" class="text-right">本次沖銷</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in picked" :key="row.receivable.id">
              <td class="mono">{{ row.receivable.receivableNumber }}</td>
              <td class="mono">{{ row.receivable.externalInvoiceNumber ?? '—' }}</td>
              <td class="mono">{{ formatDate(row.receivable.dueDate) }}</td>
              <td class="num mono">{{ formatMoney(row.receivable.balance) }}</td>
              <td class="num mono strong">{{ formatMoney(row.allocated) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <p v-if="formError" class="error" role="alert">{{ formError }}</p>
    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <template v-if="step === 'edit'">
        <el-button text @click="open = false">取消</el-button>
        <el-button type="primary" @click="goReview">下一步</el-button>
      </template>
      <template v-else>
        <p class="notice danger" role="note">
          <AppIcon
            name="alert"
            :size="15"
          />登錄後收款單無法修改；如登錄有誤，僅能由財務主管作廢。金額有誤請回上一步修改。
        </p>
        <el-button text :disabled="isSubmitting" @click="step = 'edit'">上一步</el-button>
        <el-button type="primary" :loading="isSubmitting" @click="submit">確認登錄</el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.lead {
  margin-top: 6px;
  font-size: 14px;
  color: var(--ink-3);
}

.fields {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 12px 20px;
  margin-bottom: 16px;
}

.field {
  display: grid;
  gap: 6px;
}

.field.wide {
  width: 260px;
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

.opt {
  margin-left: 6px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.date {
  width: 150px;
}

.method {
  width: 110px;
}

.reference {
  width: 180px;
}

.amount {
  width: 150px;
}

.field-error {
  font-size: 14px;
  color: var(--danger);
}

.invalid :deep(.el-input__wrapper),
.invalid :deep(.el-select__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.table-wrap {
  overflow-x: auto;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

.entry .w-check {
  width: 44px;
}

.entry .w-input {
  width: 150px;
}

/* 勾選的應收加淡藍底色，一眼看出這次沖哪幾筆 */
.entry .picked td {
  background: var(--accent-soft);
}

.allocated {
  width: 100%;
}

.balance {
  font-weight: 700;
}

.due-tag {
  margin-left: 6px;
}

.danger {
  font-weight: 600;
  color: var(--danger);
}

.warning {
  font-weight: 600;
  color: var(--warning);
}

.num {
  text-align: right;
  white-space: nowrap;
}

.state {
  padding: 24px 10px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

.row-error {
  margin: 4px 0 0;
  font-size: 14px;
  color: var(--danger);
}

/* 已分配與收款金額：相符綠色、不符紅色 */
.totals {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: baseline;
  gap: 8px;
  margin-top: 10px;
  font-size: 15px;
  color: var(--ink-2);
}

.totals b {
  font-size: 16.5px;
  color: var(--ink);
}

.slash {
  color: var(--ink-3);
}

.match {
  margin-left: 6px;
  font-weight: 700;
}

.totals.ok .match {
  color: var(--success);
}

.totals.off .match {
  color: var(--danger);
}

.facts {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 32px;
  margin: 0 0 16px;
}

.facts > div {
  display: flex;
  align-items: baseline;
  gap: 10px;
}

.facts dt {
  font-size: 13px;
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
}

.review th + th,
.review td + td {
  border-left: 1px solid var(--line-soft);
}

.strong {
  font-weight: 800;
}

.sub {
  margin-left: 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-3);
}

.notice {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 14.5px;
  line-height: 1.5;
  text-align: left;
}

.notice.danger {
  color: var(--danger);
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
  font-size: 14px;
}
</style>
