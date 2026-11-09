<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { fetchCompanyItem, fetchCompanyItems } from '@/api/companyItems'
import {
  createPurchaseOrder,
  fetchLastPurchasePrice,
  submitPurchaseOrder,
  updatePurchaseOrder,
} from '@/api/purchaseOrders'
import PurchaseOrderLinesEditor from '@/components/purchaseOrders/PurchaseOrderLinesEditor.vue'
import { unitLabel } from '@/config/companyItems'
import { emptyPurchaseLine } from '@/config/purchaseOrders'

// 新增／編輯採購單對話框（PUR-01、PUR-02）。父元件用 ref 呼叫 openCreate()／openEdit(po)，儲存成功後收到 saved 事件。
// 草稿只要求供應商；預計到貨日、明細與單價可以之後再補，送審時後端才檢查是否完整。
// 一張採購單只有一個供應商（D-003）。選第一項商品時，供應商還空著就帶入它的偏好供應商（D-015）。
// 單價預設帶入同一供應商、商品、單位最近一次核准的單價（D-002）；換供應商時先全部清空再重新帶入。
// 金額由後端計算，表單不顯示小計與合計。
const props = defineProps({
  suppliers: { type: Array, default: () => [] }, // 已啟用的供應商
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name, decimalPlaces }]
})

const emit = defineEmits(['saved'])

const emptyForm = () => ({
  supplierId: null,
  expectedArrivalDate: null,
  remark: '',
  lines: [],
})

const isOpen = ref(false)
const po = shallowRef(null) // null＝新增；有值＝編輯（詳情資料）
const formRef = ref(null)
const form = reactive(emptyForm())
const isSubmitting = ref(false)
const error = shallowRef(null)
const lineMessage = ref('')
const showSubmitErrors = ref(false)

// 商品選項（已啟用）與每項商品的詳情（可用單位要看換算）
const items = shallowRef([])
const itemDetails = ref({})
const isLoadingItems = ref(false)

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

const rules = {
  supplierId: [{ required: true, message: '請選擇供應商', trigger: 'change' }],
}

const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

const itemOptions = computed(() => {
  const options = items.value.map((i) => ({ id: i.id, label: `${i.itemCode} ${i.name}` }))
  // 編輯時已停用的商品不在清單裡，仍要顯示名稱
  for (const l of po.value?.lines ?? []) {
    if (!options.some((o) => o.id === l.companyItemId)) {
      options.push({ id: l.companyItemId, label: `${l.itemCode} ${l.itemName}` })
    }
  }
  return options
})

// 可用單位＝庫存基準單位＋已設定換算的單位
function unitOptionsOf(companyItemId) {
  const detail = itemDetails.value[companyItemId]
  if (!detail) return []
  const codes = [
    detail.baseUnit,
    ...detail.unitConversions.filter((c) => !c.baseUnit).map((c) => c.unit),
  ]
  return codes.map((code) => ({ value: code, label: unitLabel(props.units, code) }))
}

const decimalsOf = (code) => props.units.find((u) => u.code === code)?.decimalPlaces ?? 0

async function loadItemDetail(companyItemId) {
  if (itemDetails.value[companyItemId]) return itemDetails.value[companyItemId]
  const detail = await fetchCompanyItem(companyItemId)
  itemDetails.value = { ...itemDetails.value, [companyItemId]: detail }
  return detail
}

// 明細裡的商品各自的偏好供應商：下拉選單排在最前面並加標籤
const preferredCount = computed(() => {
  const counts = new Map()
  for (const l of form.lines) {
    const id = items.value.find((i) => i.id === l.companyItemId)?.preferredSupplierId
    if (id) counts.set(id, (counts.get(id) ?? 0) + 1)
  }
  return counts
})

const supplierOptions = computed(() => {
  const options = props.suppliers.map((s) => ({
    id: s.id,
    label: `${s.supplierCode} ${s.name}`,
    preferred: preferredCount.value.get(s.id) ?? 0,
  }))
  // 編輯時已停用的供應商不在清單裡，仍要顯示名稱
  if (po.value && !options.some((o) => o.id === po.value.supplier.id)) {
    const s = po.value.supplier
    options.push({ id: s.id, label: `${s.supplierCode} ${s.name}`, preferred: 0 })
  }
  return options.sort((a, b) => b.preferred - a.preferred)
})

// 查最近一次核准單價並帶入；查的時候條件變了（換了供應商、商品或單位）就不帶
async function fillHistoryPrice(row) {
  const supplierId = form.supplierId
  const { companyItemId, unit } = row
  if (!supplierId || !companyItemId || !unit) return
  try {
    const price = await fetchLastPurchasePrice({ supplierId, companyItemId, unit })
    const unchanged =
      form.supplierId === supplierId && row.companyItemId === companyItemId && row.unit === unit
    if (!unchanged || price == null) return
    row.unitPriceExcludingTax = Number(price)
    row.historyPrice = Number(price)
  } catch {
    // 查不到就讓使用者自己輸入
  }
}

const clearPrice = (row) => {
  row.unitPriceExcludingTax = undefined
  row.historyPrice = null
}

// 選或換供應商：單價全部清空，再帶入這家供應商最近一次核准的單價，避免沿用別家的價格
function changeSupplier(supplierId) {
  form.supplierId = supplierId
  form.lines.forEach((row) => {
    clearPrice(row)
    fillHistoryPrice(row)
  })
}

// 換商品：單位預設成庫存基準單位，單價清空；供應商還空著時帶入偏好供應商
async function changeItem(row, companyItemId) {
  row.companyItemId = companyItemId
  row.unit = ''
  clearPrice(row)
  try {
    const detail = await loadItemDetail(companyItemId)
    if (row.companyItemId !== companyItemId) return
    row.unit = detail.baseUnit
  } catch (e) {
    error.value = e
    return
  }
  const preferredId = items.value.find((i) => i.id === companyItemId)?.preferredSupplierId
  if (!form.supplierId && props.suppliers.some((s) => s.id === preferredId)) {
    changeSupplier(preferredId)
  } else {
    fillHistoryPrice(row)
  }
}

// 換單位：單價是以訂購單位計，所以重新帶入
function changeUnit(row, unit) {
  row.unit = unit
  clearPrice(row)
  fillHistoryPrice(row)
}

const addLine = () => form.lines.push(emptyPurchaseLine())
const removeLine = (index) => form.lines.splice(index, 1)

async function loadItems() {
  isLoadingItems.value = true
  try {
    const page = await fetchCompanyItems({ status: 'ACTIVE', page: 0, size: 100 })
    items.value = page.content
  } catch (e) {
    error.value = e
  } finally {
    isLoadingItems.value = false
  }
}

function reset() {
  error.value = null
  lineMessage.value = ''
  showSubmitErrors.value = false
}

function openCreate() {
  po.value = null
  Object.assign(form, emptyForm(), { lines: [emptyPurchaseLine()] })
  reset()
  isOpen.value = true
  loadItems()
}

function openEdit(target) {
  po.value = target
  Object.assign(form, {
    supplierId: target.supplier.id,
    expectedArrivalDate: target.expectedArrivalDate,
    remark: target.remark ?? '',
    lines: target.lines.map((l) => ({
      companyItemId: l.companyItemId,
      source: l.source,
      quantity: Number(l.quantity),
      unit: l.unit,
      unitPriceExcludingTax:
        l.unitPriceExcludingTax == null ? undefined : Number(l.unitPriceExcludingTax),
      historyPrice: null,
    })),
  })
  reset()
  isOpen.value = true
  loadItems()
  // 已有的明細要知道可用單位
  for (const id of new Set(target.lines.map((l) => l.companyItemId))) {
    loadItemDetail(id).catch((e) => (error.value = e))
  }
}

// 明細檢查（後端仍會再驗證）：商品、數量大於 0 且小數位符合單位、單位必填；送審時單價也要有
function checkLines(forSubmit) {
  if (forSubmit && !form.lines.length) return '送審前至少要有一行明細'
  for (const [i, l] of form.lines.entries()) {
    const no = `第 ${i + 1} 行`
    if (!l.companyItemId) return `${no}請選擇商品`
    if (!(Number(l.quantity) > 0)) return `${no}數量必須大於 0`
    if (!l.unit) return `${no}請選擇單位`
    if (l.unitPriceExcludingTax != null && !(Number(l.unitPriceExcludingTax) > 0)) {
      return `${no}單價必須大於 0`
    }
    if (forSubmit && l.unitPriceExcludingTax == null) return `${no}請輸入採購單價`
  }
  return ''
}

const payload = () => ({
  supplierId: form.supplierId,
  expectedArrivalDate: form.expectedArrivalDate || null,
  remark: form.remark?.trim() || null,
  lines: form.lines.map((l) => ({
    companyItemId: l.companyItemId,
    salesOrderLineId: l.source?.salesOrderLineId ?? null,
    quantity: Number(l.quantity),
    unit: l.unit,
    unitPriceExcludingTax: l.unitPriceExcludingTax ?? null,
  })),
})

const dateMessage = computed(() =>
  showSubmitErrors.value && !form.expectedArrivalDate ? '送審前請填預計到貨日' : '',
)

async function save(submitAfterSave) {
  showSubmitErrors.value = submitAfterSave
  const valid = await formRef.value?.validate().catch(() => false)
  lineMessage.value = checkLines(submitAfterSave)
  if (valid === false || lineMessage.value || dateMessage.value) return

  isSubmitting.value = true
  error.value = null
  const created = !po.value
  let saved
  try {
    saved = created
      ? await createPurchaseOrder(payload())
      : await updatePurchaseOrder(po.value.id, { ...payload(), version: po.value.version })
  } catch (e) {
    error.value = e
    isSubmitting.value = false
    return
  }

  // 已經存好了；送審失敗時不留在對話框，避免再按一次又建立一筆
  let submitFailure = null
  if (submitAfterSave) {
    try {
      saved = await submitPurchaseOrder(saved.id, { version: saved.version })
    } catch (e) {
      submitFailure = e
    }
  }
  isSubmitting.value = false
  isOpen.value = false
  emit('saved', saved, { created, submitted: submitAfterSave && !submitFailure, submitFailure })
}

defineExpose({ openCreate, openEdit })
</script>

<template>
  <el-dialog
    v-model="open"
    width="900px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        {{ po ? '編輯採購單' : '新增採購單' }}
        <span v-if="po" class="mono code">{{ po.poNumber }}</span>
      </h2>
      <p class="lead">
        {{
          po
            ? '修改完成後請送審，經採購主管核准後才算向供應商下單。'
            : '先存成草稿；預計到貨日與單價可以之後再補，送審時才會檢查。'
        }}
      </p>
    </template>

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      :disabled="isSubmitting"
      class="grid"
      @submit.prevent="save(false)"
    >
      <el-form-item
        label="供應商"
        prop="supplierId"
        for="po-supplier"
        :error="fieldErrorOf('supplierId')"
      >
        <el-select
          id="po-supplier"
          :model-value="form.supplierId"
          filterable
          placeholder="搜尋供應商編號或名稱"
          style="width: 100%"
          @update:model-value="changeSupplier"
        >
          <el-option v-for="s in supplierOptions" :key="s.id" :label="s.label" :value="s.id">
            <span>{{ s.label }}</span>
            <span v-if="s.preferred" class="preferred-tag">
              偏好供應商{{ s.preferred > 1 ? `・${s.preferred} 項` : '' }}
            </span>
          </el-option>
        </el-select>
        <div class="help">只能選已啟用的供應商；選第一項商品時，會自動帶入它的偏好供應商。</div>
      </el-form-item>

      <el-form-item for="po-date" :error="dateMessage || fieldErrorOf('expectedArrivalDate')">
        <template #label>預計到貨日<span class="opt">送審時必填</span></template>
        <el-date-picker
          id="po-date"
          v-model="form.expectedArrivalDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="選擇日期"
          style="width: 100%"
        />
      </el-form-item>

      <el-form-item for="po-remark" class="full" :error="fieldErrorOf('remark')">
        <template #label>備註<span class="opt">選填</span></template>
        <el-input id="po-remark" v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
      </el-form-item>

      <el-form-item class="full">
        <template #label>明細<span class="opt">送審時至少一行，每一行都要有單價</span></template>
        <div class="help top">
          單價是以訂購單位計的未稅單價；會先帶入這家供應商最近一次核准的單價，可以修改。
        </div>
        <PurchaseOrderLinesEditor
          v-model="form.lines"
          :item-options="itemOptions"
          :unit-options-of="unitOptionsOf"
          :decimals-of="decimalsOf"
          :loading="isLoadingItems"
          :disabled="isSubmitting"
          :show-errors="showSubmitErrors"
          @change-item="changeItem"
          @change-unit="changeUnit"
          @add="addLine"
          @remove="removeLine"
        />
        <div v-if="lineMessage" class="field-error" role="alert">{{ lineMessage }}</div>
      </el-form-item>
    </el-form>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
      <span v-if="error.traceId" class="mono">（追蹤碼 {{ error.traceId }}）</span>
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <template v-if="po">
        <el-button type="primary" :loading="isSubmitting" @click="save(false)">儲存變更</el-button>
      </template>
      <template v-else>
        <el-button :loading="isSubmitting" @click="save(false)">儲存草稿</el-button>
        <el-button type="primary" :loading="isSubmitting" @click="save(true)">儲存並送審</el-button>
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

.code {
  margin-left: 10px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-3);
}

.lead {
  margin-top: 6px;
  font-size: 13px;
  color: var(--ink-3);
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.grid .full {
  grid-column: 1 / -1;
}

.opt {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 400;
  color: var(--ink-3);
}

.preferred-tag {
  float: right;
  margin-left: 16px;
  padding: 0 8px;
  border-radius: var(--r-xs);
  background: var(--accent-soft);
  font-size: 11px;
  font-weight: 700;
  color: var(--accent-strong);
}

.help {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--ink-3);
}

.help.top {
  margin: 0 0 10px;
}

.field-error {
  width: 100%;
  margin-top: 6px;
  font-size: 12px;
  color: var(--danger);
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 13px;
  font-weight: 600;
}

@media (max-width: 760px) {
  .grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
