<script setup>
import { computed, reactive, ref, shallowRef, watch } from 'vue'

import { fetchApplicablePrice } from '@/api/applicablePrices'
import { fetchCompanyItem } from '@/api/companyItems'
import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import {
  createSalesOrder,
  fetchResponsibleSalesOptions,
  submitSalesOrder,
  updateSalesOrder,
} from '@/api/salesOrders'
import SalesOrderLinesEditor from '@/components/salesOrders/SalesOrderLinesEditor.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { DELIVERY_METHOD_LABELS, decimalsOf } from '@/config/salesOrders'
import { useAuthStore } from '@/stores/auth'
import { todayDate } from '@/utils/format'

// 新增／編輯銷售訂單對話框（SAL-01、SAL-02）。父元件用 ref 呼叫 openCreate()／openEdit(order)，儲存成功後收到 saved 事件。
// 草稿只要求客戶；交貨資料與明細可以之後再補，送審時後端才檢查是否完整。
// 新增時可以「儲存並送審」：先建立，再送審（兩支 API）。單價由後端在送審時取生效價格，這裡只顯示參考。
const props = defineProps({
  customers: { type: Array, default: () => [] }, // 已啟用的客戶
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name, decimalPlaces }]
})

const emit = defineEmits(['saved'])

const authStore = useAuthStore()

const emptyForm = () => ({
  customerId: null,
  customerOrderNumber: '',
  orderDate: todayDate(), // 訂單日期：後端依這一天取價，預設今天、不能是未來
  responsibleSalesUserId: null,
  requestedDeliveryDate: null,
  deliveryMethod: 'DELIVERY',
  deliveryAddress: '',
  contactName: '',
  contactPhone: '',
  remark: '',
  lines: [],
})

const isOpen = ref(false)
const order = shallowRef(null) // null＝新增；有值＝編輯（詳情資料）
const formRef = ref(null)
const form = reactive(emptyForm())
const isSubmitting = ref(false)
const error = shallowRef(null)
const lineMessage = ref('')

// 這位客戶可下單的客戶料號（啟用中），每筆附可用單位與換算；價格另外依訂單日期向後端查
const itemOptions = shallowRef([])
const isLoadingItems = ref(false)

// 每一行的價格：選好客戶料號與單位後，向後端查訂單日期那一天適用的價格（GET /prices/applicable）。
// 後端先找客戶價格，沒有才用標準售價；單價能不能改也由後端決定（unitPriceEditable）。
// 同一組「客戶料號＋單位＋訂單日期」只查一次，結果放在 priceResults：
//   { status: 'loading' | 'ready' | 'error', current, error }，current 是 null 代表那一天沒有價格
const priceResults = reactive(new Map())
// 訂單日期是未來時後端不給取價，所以不查
const priceKeyOf = (row) =>
  row.customerItemMappingId && row.unit && form.orderDate && form.orderDate <= todayDate()
    ? `${row.customerItemMappingId}|${row.unit}|${form.orderDate}`
    : ''
const priceOf = (row) => priceResults.get(priceKeyOf(row)) ?? null

async function loadPrice(row) {
  const key = priceKeyOf(row)
  if (!key || priceResults.has(key)) return
  priceResults.set(key, { status: 'loading', current: null, error: null })
  try {
    const result = await fetchApplicablePrice({
      customerItemMappingId: row.customerItemMappingId,
      unit: row.unit,
      date: form.orderDate,
    })
    priceResults.set(key, { status: 'ready', current: result.current, error: null })
  } catch (e) {
    priceResults.set(key, { status: 'error', current: null, error: e })
  }
}

// 明細的客戶料號、單位或訂單日期一變，就補查還沒查過的價格
watch(
  () => form.lines.map(priceKeyOf).join(','),
  () => form.lines.forEach(loadPrice),
)
// 客戶價格不能改單價：查到是客戶價格（或沒有價格）時，把這一行原本填的單價清掉，免得送審被後端擋
watch(
  () => form.lines.map((row) => `${priceKeyOf(row)}:${priceOf(row)?.status}`).join(','),
  () => {
    for (const row of form.lines) {
      const result = priceOf(row)
      if (result?.status === 'ready' && !result.current?.unitPriceEditable) {
        row.requestedUnitPrice = undefined
      }
    }
  },
)

// 使用者改了訂單日期：底價可能不同，已經調過的單價不再適用，全部清掉重新帶入
function changeOrderDate() {
  form.lines.forEach((row) => (row.requestedUnitPrice = undefined))
}
const isFutureDate = (date) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}` >
  todayDate()

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

// 負責業務：名單由後端提供（啟用中的業務，GET /sales-orders/responsible-sales-options），開啟表單時才查。
// 不指定時後端會用建立者；建立者不是業務時必須指定（12 號文件）。不合規定時後端回 SO_RESPONSIBLE_SALES_INVALID。
const {
  data: salesUsers,
  isLoading: isLoadingSales,
  error: salesError,
  reload: loadSalesOptions,
} = useAsync(fetchResponsibleSalesOptions, { immediate: false })
// 編輯時，原本指派的人如果已經不在名單裡（例如帳號停用），仍然列出來但不能再選，避免一打開就被換掉
const salesOptions = computed(() => {
  const users = salesUsers.value ?? []
  const current = order.value?.responsibleSales
  return current && !users.some((u) => u.id === current.id)
    ? [{ ...current, disabled: true }, ...users]
    : users
})

const rules = {
  customerId: [{ required: true, message: '請選擇客戶', trigger: 'change' }],
  // 後端規定訂單日期不能是未來（SO_ORDER_DATE_INVALID），可以是過去（補登的訂單）；今天以台北時間為準
  orderDate: [
    { required: true, message: '請選擇訂單日期', trigger: 'change' },
    {
      validator: (rule, value, callback) =>
        value && value > todayDate() ? callback(new Error('訂單日期不可為未來日期')) : callback(),
      trigger: 'change',
    },
  ],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

async function loadItemOptions(customerId) {
  itemOptions.value = []
  if (!customerId) return
  isLoadingItems.value = true
  try {
    const mappingPage = await fetchCustomerItemMappings({
      customerId,
      status: 'ACTIVE',
      page: 0,
      size: 100,
    })
    // 可用單位＝庫存基準單位＋已設定換算的單位，要查公司料號詳情
    const itemIds = [...new Set(mappingPage.content.map((m) => m.companyItem.id))]
    const items = await Promise.all(itemIds.map((id) => fetchCompanyItem(id)))
    itemOptions.value = mappingPage.content.map((m) => {
      const item = items.find((i) => i.id === m.companyItem.id)
      // 基準單位在最前面，不顯示換算；其他單位附「1 單位＝多少基準單位」，例如箱的 factorText 是「50 支」
      const baseText = unitLabel(props.units, item.baseUnit)
      const conversions = [
        { unit: item.baseUnit, factorText: '' },
        ...item.unitConversions
          .filter((c) => !c.baseUnit)
          .map((c) => ({ unit: c.unit, factorText: `${formatFactor(c.factor)} ${baseText}` })),
      ]
      return {
        id: m.id,
        label: `${m.customerItemCode} ${m.companyItem.name}`,
        units: conversions.map(({ unit, factorText }) => ({
          value: unit,
          label: unitLabel(props.units, unit),
          factorText,
        })),
      }
    })
  } catch (e) {
    error.value = e
  } finally {
    isLoadingItems.value = false
  }
}

// 換客戶：明細屬於客戶，所以清空；交貨資料若還沒填，帶入客戶的聯絡人、電話、地址
function changeCustomer(customerId) {
  form.customerId = customerId
  form.lines = []
  const customer = props.customers.find((c) => c.id === customerId)
  if (customer) {
    if (!form.deliveryAddress) form.deliveryAddress = customer.address ?? ''
    if (!form.contactName) form.contactName = customer.contactName ?? ''
    if (!form.contactPhone) form.contactPhone = customer.phone ?? ''
  }
  loadItemOptions(customerId)
}

function openCreate() {
  order.value = null
  priceResults.clear() // 每次開啟都重新查價格，不用上一次的結果
  Object.assign(form, emptyForm())
  itemOptions.value = []
  error.value = null
  lineMessage.value = ''
  isOpen.value = true
  // 名單查到後，自己在名單裡（自己是業務）就先選自己；使用者已經選了別人就不動
  loadSalesOptions().then(() => {
    const me = authStore.user?.id
    if (
      !order.value &&
      !form.responsibleSalesUserId &&
      salesOptions.value.some((u) => u.id === me)
    ) {
      form.responsibleSalesUserId = me
    }
  })
}

function openEdit(target) {
  order.value = target
  priceResults.clear()
  Object.assign(form, {
    customerId: target.customer.id,
    customerOrderNumber: target.customerOrderNumber ?? '',
    orderDate: target.orderDate,
    responsibleSalesUserId: target.responsibleSales?.id ?? null,
    requestedDeliveryDate: target.requestedDeliveryDate,
    deliveryMethod: target.deliveryMethod ?? 'DELIVERY',
    deliveryAddress: target.deliveryAddress ?? '',
    contactName: target.contactName ?? '',
    contactPhone: target.contactPhone ?? '',
    remark: target.remark ?? '',
    lines: target.lines.map((l) => ({
      customerItemMappingId: l.customerItemMappingId,
      quantity: Number(l.quantity),
      unit: l.unit,
      // 業務之前填的單價；沒填過（用底價）就是空的
      requestedUnitPrice: l.requestedUnitPrice == null ? undefined : Number(l.requestedUnitPrice),
      // 這一行自己填的交期；沿用表頭的就是空的
      requestedDeliveryDate: l.requestedDeliveryDate ?? null,
    })),
  })
  error.value = null
  lineMessage.value = ''
  isOpen.value = true
  loadItemOptions(target.customer.id)
  loadSalesOptions()
}

// 明細檢查：每列都要選料號、數量大於 0 且小數位符合單位、單位必填；
// 同料號、同單位、同交期只能一列（交期不同可以分開，沒填交期的用表頭的要求交期比對；後端仍會再驗證）
function checkLines() {
  const seen = new Set()
  for (const [i, l] of form.lines.entries()) {
    const no = `明細 #${i + 1}：`
    if (!l.customerItemMappingId) return `${no}請選擇客戶料號`
    if (!(Number(l.quantity) > 0)) return `${no}數量必須大於 0`
    if (!l.unit) return `${no}請選擇單位`
    const decimals = decimalsOf(props.units, l.unit)
    if ((String(l.quantity).split('.')[1]?.length ?? 0) > decimals) {
      return decimals
        ? `${no}「${unitLabel(props.units, l.unit)}」最多 ${decimals} 位小數`
        : `${no}「${unitLabel(props.units, l.unit)}」不可有小數`
    }
    const deliveryDate = l.requestedDeliveryDate || form.requestedDeliveryDate || ''
    const key = `${l.customerItemMappingId}-${l.unit}-${deliveryDate}`
    if (seen.has(key)) return `${no}與前述明細的料號、單位、交期皆相同，請合併為一行`
    seen.add(key)
  }
  return ''
}

const orNull = (value) => value?.trim() || null
const isDelivery = computed(() => form.deliveryMethod === 'DELIVERY')

const payload = () => ({
  customerId: form.customerId,
  customerOrderNumber: orNull(form.customerOrderNumber),
  orderDate: form.orderDate,
  responsibleSalesUserId: form.responsibleSalesUserId || null,
  requestedDeliveryDate: form.requestedDeliveryDate || null,
  deliveryMethod: form.deliveryMethod,
  // 客戶自取不需要交貨地點與收貨聯絡資訊
  deliveryAddress: isDelivery.value ? orNull(form.deliveryAddress) : null,
  contactName: isDelivery.value ? orNull(form.contactName) : null,
  contactPhone: isDelivery.value ? orNull(form.contactPhone) : null,
  remark: orNull(form.remark),
  lines: form.lines.map((l) => ({
    customerItemMappingId: l.customerItemMappingId,
    quantity: Number(l.quantity),
    unit: l.unit,
    // 沒有調整單價就不送，後端會用底價
    requestedUnitPrice: l.requestedUnitPrice ?? null,
    // 沒填就不送，後端沿用表頭的要求交期
    requestedDeliveryDate: l.requestedDeliveryDate || null,
  })),
})

async function save(submitAfterSave) {
  const valid = await formRef.value?.validate().catch(() => false)
  lineMessage.value = checkLines()
  if (valid === false || lineMessage.value) return

  isSubmitting.value = true
  error.value = null
  const created = !order.value
  let saved
  try {
    saved = created
      ? await createSalesOrder(payload())
      : await updateSalesOrder(order.value.id, { ...payload(), version: order.value.version })
  } catch (e) {
    error.value = e
    isSubmitting.value = false
    return
  }

  // 已經存好了；送審失敗時不留在對話框，避免再按一次又建立一筆
  let submitFailure = null
  if (submitAfterSave) {
    try {
      saved = await submitSalesOrder(saved.id, { version: saved.version })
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
    width="1040px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        {{ order ? '編輯訂單' : '新增訂單' }}
        <span v-if="order" class="mono code">{{ order.soNumber }}</span>
      </h2>
      <p class="lead">
        {{
          order
            ? '修改完成後請送審，經業務主管核准後將預留庫存。'
            : '可先儲存為草稿；交貨資料與明細可稍後補填，送審時將進行檢查。'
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
        label="客戶"
        prop="customerId"
        for="so-customer"
        :error="fieldErrorOf('customerId')"
      >
        <el-select
          id="so-customer"
          :model-value="form.customerId"
          filterable
          placeholder="搜尋客戶編號或名稱"
          style="width: 100%"
          @update:model-value="changeCustomer"
        >
          <el-option
            v-for="c in customers"
            :key="c.id"
            :label="`${c.customerCode} ${c.name}`"
            :value="c.id"
          />
        </el-select>
        <div class="help">僅能選擇已啟用的客戶；更換客戶將清空明細。</div>
      </el-form-item>

      <el-form-item label="負責業務" for="so-sales" :error="fieldErrorOf('responsibleSalesUserId')">
        <el-select
          id="so-sales"
          v-model="form.responsibleSalesUserId"
          filterable
          clearable
          placeholder="未指定時由建立者負責"
          :loading="isLoadingSales"
          style="width: 100%"
        >
          <el-option
            v-for="u in salesOptions"
            :key="u.id"
            :label="u.name"
            :value="u.id"
            :disabled="u.disabled"
          />
        </el-select>
        <div v-if="salesError" class="field-error" role="alert">
          {{ salesError.message }}
          <button type="button" class="link-btn" @click="loadSalesOptions">重新載入</button>
        </div>
        <div v-else class="help">
          可選擇啟用中的業務人員；未指定時由建立者負責，若建立者非業務人員則必須指定。
        </div>
      </el-form-item>

      <el-form-item for="so-order-number" :error="fieldErrorOf('customerOrderNumber')">
        <template #label>客戶單號<span class="opt">選填</span></template>
        <el-input id="so-order-number" v-model="form.customerOrderNumber" maxlength="50" />
      </el-form-item>

      <el-form-item
        label="訂單日期"
        prop="orderDate"
        for="so-order-date"
        :error="fieldErrorOf('orderDate')"
      >
        <el-date-picker
          id="so-order-date"
          v-model="form.orderDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="選擇日期"
          :clearable="false"
          :disabled-date="isFutureDate"
          style="width: 100%"
          @change="changeOrderDate"
        />
        <div class="help">明細價格依此日期取價，不可選擇未來日期。</div>
      </el-form-item>

      <el-form-item for="so-date" :error="fieldErrorOf('requestedDeliveryDate')">
        <template #label>要求交期<span class="opt">整張訂單共用</span></template>
        <el-date-picker
          id="so-date"
          v-model="form.requestedDeliveryDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="選擇日期"
          style="width: 100%"
        />
        <div class="help">未另填交期的明細將沿用此日期；送審時每一行皆須有交期。</div>
      </el-form-item>

      <el-form-item label="交貨方式">
        <el-radio-group v-model="form.deliveryMethod">
          <el-radio v-for="(label, value) in DELIVERY_METHOD_LABELS" :key="value" :value="value">
            {{ label }}
          </el-radio>
        </el-radio-group>
      </el-form-item>

      <template v-if="isDelivery">
        <el-form-item for="so-address" class="full" :error="fieldErrorOf('deliveryAddress')">
          <template #label>交貨地址<span class="opt">貨運時送審必填</span></template>
          <el-input id="so-address" v-model="form.deliveryAddress" maxlength="200" />
        </el-form-item>
        <el-form-item for="so-contact" :error="fieldErrorOf('contactName')">
          <template #label>收貨聯絡人<span class="opt">貨運時送審必填</span></template>
          <el-input id="so-contact" v-model="form.contactName" maxlength="50" />
        </el-form-item>
        <el-form-item for="so-phone" :error="fieldErrorOf('contactPhone')">
          <template #label>收貨電話<span class="opt">貨運時送審必填</span></template>
          <el-input id="so-phone" v-model="form.contactPhone" type="tel" maxlength="30" />
        </el-form-item>
      </template>

      <el-form-item for="so-remark" class="full" :error="fieldErrorOf('remark')">
        <template #label>備註<span class="opt">選填</span></template>
        <el-input id="so-remark" v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
      </el-form-item>

      <el-form-item class="full">
        <template #label>明細<span class="opt">送審時須至少一行</span></template>
        <div class="help top">
          單價依訂單日期帶入：客戶價格無法修改；無客戶價格時帶入標準售價，可向上調整，但不得低於帶入價格。單價於送審時保存，核准後不受日後調價影響。
        </div>
        <SalesOrderLinesEditor
          v-model="form.lines"
          :item-options="itemOptions"
          :price-of="priceOf"
          :header-delivery-date="form.requestedDeliveryDate ?? ''"
          :loading="isLoadingItems"
          :disabled="isSubmitting || !form.customerId"
        />
        <div v-if="!form.customerId" class="help">請先選擇客戶，再加入明細。</div>
        <div v-else-if="!isLoadingItems && !itemOptions.length" class="help">
          此客戶尚無啟用中的客戶料號，請先至「客戶料號與價格」建立。
        </div>
        <div v-if="lineMessage" class="field-error" role="alert">{{ lineMessage }}</div>
      </el-form-item>
    </el-form>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <template v-if="order">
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
  font-size: 13px;
  font-weight: 400;
  color: var(--ink-3);
}

/* 名單載入失敗時的重新載入按鈕 */
.link-btn {
  margin-left: 8px;
  padding: 0;
  border: 0;
  background: none;
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
}

.link-btn:hover {
  text-decoration: underline;
}

.help {
  width: 100%;
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.4;
  color: var(--ink-3);
}

.help.top {
  margin: 0 0 10px;
}

.field-error {
  width: 100%;
  margin-top: 6px;
  font-size: 13px;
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
