<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { fetchCompanyItem } from '@/api/companyItems'
import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import { fetchCustomerPrices } from '@/api/customerPrices'
import { createSalesOrder, submitSalesOrder, updateSalesOrder } from '@/api/salesOrders'
import SalesOrderLinesEditor from '@/components/salesOrders/SalesOrderLinesEditor.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { DELIVERY_METHOD_LABELS, decimalsOf } from '@/config/salesOrders'
import { useAuthStore } from '@/stores/auth'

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

// 這位客戶可下單的客戶料號（啟用中），每筆附可用單位、換算與生效價格
const itemOptions = shallowRef([])
const isLoadingItems = ref(false)

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

// 負責業務：預設是建立者本人。可以指定的業務名單目前沒有 API，先只列自己（待確認）
const salesOptions = computed(() => {
  const me = authStore.user ? [{ id: authStore.user.id, name: authStore.user.name }] : []
  const current = order.value?.responsibleSales
  return current && current.id !== authStore.user?.id ? [current, ...me] : me
})

const rules = {
  customerId: [{ required: true, message: '請選擇客戶', trigger: 'change' }],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

async function loadItemOptions(customerId) {
  itemOptions.value = []
  if (!customerId) return
  isLoadingItems.value = true
  try {
    const [mappingPage, pricePage] = await Promise.all([
      fetchCustomerItemMappings({ customerId, status: 'ACTIVE', page: 0, size: 100 }),
      fetchCustomerPrices({ status: 'ACTIVE', page: 0, size: 100 }),
    ])
    // 可用單位＝庫存基準單位＋已設定換算的單位，要查公司料號詳情
    const itemIds = [...new Set(mappingPage.content.map((m) => m.companyItem.id))]
    const items = await Promise.all(itemIds.map((id) => fetchCompanyItem(id)))
    itemOptions.value = mappingPage.content.map((m) => {
      const item = items.find((i) => i.id === m.companyItem.id)
      const priceOf = (unit) =>
        pricePage.content.find((p) => p.customerItemMappingId === m.id && p.pricingUnit === unit)
          ?.unitPriceExcludingTax ?? null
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
          price: priceOf(unit) == null ? null : Number(priceOf(unit)),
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
  Object.assign(form, emptyForm(), { responsibleSalesUserId: authStore.user?.id ?? null })
  itemOptions.value = []
  error.value = null
  lineMessage.value = ''
  isOpen.value = true
}

function openEdit(target) {
  order.value = target
  Object.assign(form, {
    customerId: target.customer.id,
    customerOrderNumber: target.customerOrderNumber ?? '',
    responsibleSalesUserId: target.responsibleSales?.id ?? authStore.user?.id ?? null,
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
    })),
  })
  error.value = null
  lineMessage.value = ''
  isOpen.value = true
  loadItemOptions(target.customer.id)
}

// 明細檢查：每列都要選料號、數量大於 0 且小數位符合單位、單位必填；同料號同單位只能一列（後端仍會再驗證）
function checkLines() {
  const seen = new Set()
  for (const [i, l] of form.lines.entries()) {
    const no = `第 ${i + 1} 行`
    if (!l.customerItemMappingId) return `${no}請選擇客戶料號`
    if (!(Number(l.quantity) > 0)) return `${no}數量必須大於 0`
    if (!l.unit) return `${no}請選擇單位`
    const decimals = decimalsOf(props.units, l.unit)
    if ((String(l.quantity).split('.')[1]?.length ?? 0) > decimals) {
      return decimals
        ? `${no}「${unitLabel(props.units, l.unit)}」最多 ${decimals} 位小數`
        : `${no}「${unitLabel(props.units, l.unit)}」不能有小數`
    }
    const key = `${l.customerItemMappingId}-${l.unit}`
    if (seen.has(key)) return `${no}與前面的料號、單位重複，請合併成一行`
    seen.add(key)
  }
  return ''
}

const orNull = (value) => value?.trim() || null
const isDelivery = computed(() => form.deliveryMethod === 'DELIVERY')

const payload = () => ({
  customerId: form.customerId,
  customerOrderNumber: orNull(form.customerOrderNumber),
  responsibleSalesUserId: form.responsibleSalesUserId,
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
    // 修改是整份取代，訂單日期必填；表單還沒有這個欄位，先沿用原本的日期
    saved = created
      ? await createSalesOrder(payload())
      : await updateSalesOrder(order.value.id, {
          ...payload(),
          orderDate: order.value.orderDate,
          version: order.value.version,
        })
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
    width="900px"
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
            ? '修改完成後請送審，經業務主管核准後才會預留庫存。'
            : '先存成草稿；交貨資料與明細可以之後再補，送審時才會檢查。'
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
        <div class="help">只能選已啟用的客戶；換客戶會清空明細。</div>
      </el-form-item>

      <el-form-item for="so-sales" :error="fieldErrorOf('responsibleSalesUserId')">
        <template #label>負責業務<span class="pending-tag">待確認</span></template>
        <el-select id="so-sales" v-model="form.responsibleSalesUserId" style="width: 100%">
          <el-option v-for="u in salesOptions" :key="u.id" :label="u.name" :value="u.id" />
        </el-select>
        <div class="help">目前只能選自己；可以指定的業務名單還在確認中。</div>
      </el-form-item>

      <el-form-item for="so-order-number" :error="fieldErrorOf('customerOrderNumber')">
        <template #label>客戶訂單編號<span class="opt">選填</span></template>
        <el-input id="so-order-number" v-model="form.customerOrderNumber" maxlength="50" />
      </el-form-item>

      <el-form-item for="so-date" :error="fieldErrorOf('requestedDeliveryDate')">
        <template #label>要求交期<span class="opt">送審時必填</span></template>
        <el-date-picker
          id="so-date"
          v-model="form.requestedDeliveryDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="選擇日期"
          style="width: 100%"
        />
      </el-form-item>

      <el-form-item label="交貨方式" class="full">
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
        <template #label>明細<span class="opt">送審時至少一行</span></template>
        <div class="help top">
          單價是目前生效的未稅價格，僅供參考；送審時以當下生效價格保存，核准後不受之後調價影響。
        </div>
        <SalesOrderLinesEditor
          v-model="form.lines"
          :item-options="itemOptions"
          :loading="isLoadingItems"
          :disabled="isSubmitting || !form.customerId"
        />
        <div v-if="!form.customerId" class="help">先選客戶，才能加入明細。</div>
        <div v-else-if="!isLoadingItems && !itemOptions.length" class="help">
          這位客戶還沒有啟用中的客戶料號，請先到「客戶料號與價格」建立。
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
  font-size: 12px;
  font-weight: 400;
  color: var(--ink-3);
}

/* 還沒定案的欄位 */
.pending-tag {
  margin-left: 8px;
  padding: 1px 8px;
  border-radius: var(--r-xs);
  background: var(--warning-soft);
  font-size: 11px;
  font-weight: 700;
  color: var(--warning);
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
