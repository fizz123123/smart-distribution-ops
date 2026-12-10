<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import {
  createCompanyItem,
  replaceUnitConversions,
  submitCompanyItem,
  updateCompanyItem,
} from '@/api/companyItems'
import { fetchSuppliers } from '@/api/suppliers'
import UnitConversionsEditor from '@/components/companyItems/UnitConversionsEditor.vue'
import {
  conversionError,
  conversionPayload,
  formatFactor,
  preferredSupplierText,
} from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'

// 新增／編輯商品的抽屜表單，從右邊滑出（MDM-02）。父元件用 ref 呼叫 openCreate()／openEdit(item)（item 是詳情資料），儲存成功後收到 saved 事件。
// 新增、編輯都在同一個表單改基本資料和單位換算（後端是兩支 API：先存基本資料，再整組取代單位換算）。
// 編輯時依「狀態＋權限」決定哪些能改，不能改的反灰：草稿、退回可改全部；啟用中只能改偏好供應商和單位換算。
// 安全庫存不在這裡改，由採購主管在詳情頁另外修改並填原因。
// 偏好供應商只能選啟用中的供應商（後端規則）；沒有查看供應商權限時只顯示目前的設定，原值照送（後端收到 null 會清掉）。
defineProps({
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name }]
})

const emit = defineEmits(['saved'])

const authStore = useAuthStore()

const emptyForm = () => ({
  itemCode: '',
  name: '',
  baseUnit: '',
  preferredSupplierId: null,
  conversions: [],
})

const isOpen = ref(false)
const item = shallowRef(null) // null＝新增；有值＝編輯
const formRef = ref(null)
const form = reactive(emptyForm())
const isSubmitting = ref(false)
const error = shallowRef(null)
const conversionMessage = ref('')
const canEditBasic = ref(true) // 公司料號、品名、庫存基準單位
const canEditConversions = ref(true)
const canEditSupplier = ref(false)

// 偏好供應商的選項：啟用中的供應商。編輯時原本選的供應商可能已停用，補上才顯示得出名稱
const suppliers = shallowRef([])
const isLoadingSuppliers = ref(false)
const supplierOptions = computed(() => {
  const current = item.value?.preferredSupplier
  return current && !suppliers.value.some((s) => s.id === current.id)
    ? [current, ...suppliers.value]
    : suppliers.value
})

async function loadSuppliers() {
  if (!canEditSupplier.value) return
  isLoadingSuppliers.value = true
  try {
    const page = await fetchSuppliers({ status: 'ACTIVE', page: 0, size: 100 })
    suppliers.value = page.content
  } catch (e) {
    error.value = e
  } finally {
    isLoadingSuppliers.value = false
  }
}

// 已有單位換算時不能改基準單位（既有倍率都以舊單位計算）
const isBaseUnitLocked = computed(() => conversionRows(item.value).length > 0)

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

// 驗證規則：前端先擋明顯錯誤，後端仍會再驗證一次
const rules = {
  itemCode: [
    { required: true, message: '請輸入公司料號', trigger: 'blur' },
    {
      pattern: /^\s*[A-Za-z0-9][A-Za-z0-9._/-]*\s*$/,
      message: '以英文或數字開頭，可包含 . _ / -',
      trigger: 'blur',
    },
  ],
  name: [{ required: true, message: '請輸入品名', trigger: 'blur' }],
  baseUnit: [{ required: true, message: '請選擇庫存基準單位', trigger: 'change' }],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

// 詳情裡的單位換算（不含基準單位那一列）轉成表單列
const conversionRows = (target) =>
  (target?.unitConversions ?? [])
    .filter((c) => !c.baseUnit)
    .map((c) => ({ unit: c.unit, factor: Number(c.factor) }))

function reset(target, { basic = true, conversions = true, supplier } = {}) {
  item.value = target
  canEditBasic.value = basic
  canEditConversions.value = conversions
  // 新增時只看權限；編輯時由詳情頁依狀態與權限決定
  canEditSupplier.value = supplier ?? authStore.hasPermission('SUPPLIER_VIEW')
  Object.assign(form, emptyForm())
  if (target) {
    Object.assign(form, {
      itemCode: target.itemCode,
      name: target.name,
      baseUnit: target.baseUnit,
      preferredSupplierId: target.preferredSupplier?.id ?? null,
      conversions: conversionRows(target),
    })
  }
  error.value = null
  conversionMessage.value = ''
  isOpen.value = true
  loadSuppliers()
}

const openCreate = () => reset(null)
// editable：{ basic, conversions, supplier }，由詳情頁依狀態與權限決定
const openEdit = (target, editable) => reset(target, editable)

const lead = computed(() => {
  if (!item.value) return '可先儲存為草稿，或直接送審；經採購主管核准後，即可在訂單與採購單中使用。'
  if (canEditBasic.value) return '修改完成後請送審，經採購主管核准後生效。'
  return '商品已啟用，公司料號、品名、庫存基準單位無法修改；偏好供應商、單位換算的修改將記錄於異動紀錄。'
})

const payload = () => ({
  itemCode: form.itemCode.trim().toUpperCase(),
  name: form.name.trim(),
  baseUnit: form.baseUnit,
  preferredSupplierId: form.preferredSupplierId,
})

async function save(submitAfterSave) {
  if (item.value) return saveEdit()
  const valid = await formRef.value?.validate().catch(() => false)
  conversionMessage.value = conversionError(form.conversions, form.baseUnit)
  if (valid === false || conversionMessage.value) return

  isSubmitting.value = true
  error.value = null
  let saved
  try {
    saved = await createCompanyItem(payload())
  } catch (e) {
    error.value = e
    isSubmitting.value = false
    return
  }

  // 商品已經建好了；後面任一步失敗都不留在表單，避免再按一次又建立一筆
  let conversionFailure = null
  if (form.conversions.length) {
    try {
      saved = await replaceUnitConversions(saved.id, {
        unitConversions: conversionPayload(form.conversions),
        version: saved.version,
      })
    } catch (e) {
      conversionFailure = e
    }
  }

  // 單位換算沒存成功就先不送審，讓使用者補設定後再送
  let submitFailure = null
  if (submitAfterSave && !conversionFailure) {
    try {
      saved = await submitCompanyItem(saved.id, { version: saved.version })
    } catch (e) {
      submitFailure = e
    }
  }
  isSubmitting.value = false
  isOpen.value = false
  emit('saved', saved, {
    created: true,
    submitted: submitAfterSave && !conversionFailure && !submitFailure,
    conversionFailure,
    submitFailure,
  })
}

// 編輯：只送有改、而且能改的部分。基本資料和偏好供應商是同一支 API（啟用中只能改偏好供應商）
async function saveEdit() {
  const original = item.value
  const basicChanged =
    canEditBasic.value &&
    (payload().itemCode !== original.itemCode ||
      payload().name !== original.name ||
      payload().baseUnit !== original.baseUnit)
  const supplierChanged =
    canEditSupplier.value && form.preferredSupplierId !== (original.preferredSupplier?.id ?? null)
  const infoChanged = basicChanged || supplierChanged
  const conversionsChanged =
    canEditConversions.value &&
    JSON.stringify(conversionPayload(form.conversions)) !==
      JSON.stringify(conversionPayload(conversionRows(original)))

  if (basicChanged) {
    const valid = await formRef.value?.validate().catch(() => false)
    if (valid === false) return
  }
  conversionMessage.value = conversionsChanged
    ? conversionError(form.conversions, form.baseUnit)
    : ''
  if (conversionMessage.value) return
  if (!infoChanged && !conversionsChanged) {
    isOpen.value = false
    return
  }

  isSubmitting.value = true
  error.value = null
  let saved = original
  try {
    if (infoChanged) {
      saved = await updateCompanyItem(original.id, { ...payload(), version: saved.version })
    }
  } catch (e) {
    error.value = e
    isSubmitting.value = false
    return
  }

  let conversionFailure = null
  if (conversionsChanged) {
    try {
      saved = await replaceUnitConversions(original.id, {
        unitConversions: conversionPayload(form.conversions),
        version: saved.version,
      })
    } catch (e) {
      // 基本資料沒改時留在表單讓使用者修正；已存了基本資料就關掉，由詳情頁提示哪一塊沒存成功
      if (!infoChanged) {
        error.value = e
        isSubmitting.value = false
        return
      }
      conversionFailure = e
    }
  }
  isSubmitting.value = false
  isOpen.value = false
  emit('saved', saved, { created: false, conversionFailure })
}

defineExpose({ openCreate, openEdit })
</script>

<template>
  <el-drawer
    v-model="open"
    class="form-drawer"
    direction="rtl"
    size="min(640px, 100vw)"
    :close-on-click-modal="false"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        {{ item ? '編輯商品' : '新增商品' }}
        <span v-if="item" class="mono code">{{ item.itemCode }}</span>
      </h2>
      <p class="lead">{{ lead }}</p>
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
        label="公司料號"
        prop="itemCode"
        for="item-code"
        :error="fieldErrorOf('itemCode')"
      >
        <el-input
          id="item-code"
          :model-value="form.itemCode"
          maxlength="50"
          placeholder="例如：PEP-38-10"
          class="mono"
          :disabled="!canEditBasic"
          @update:model-value="form.itemCode = $event.toUpperCase()"
        />
        <div class="help">料號不可與其他商品重複，啟用後無法修改。</div>
      </el-form-item>

      <el-form-item
        label="庫存基準單位"
        prop="baseUnit"
        for="item-base-unit"
        :error="fieldErrorOf('baseUnit')"
      >
        <el-select
          id="item-base-unit"
          v-model="form.baseUnit"
          placeholder="請選擇"
          :disabled="isBaseUnitLocked || !canEditBasic"
          style="width: 100%"
        >
          <el-option v-for="u in units" :key="u.code" :label="u.name" :value="u.code" />
        </el-select>
        <div class="help">
          {{
            isBaseUnitLocked
              ? '已設定單位換算；如需修改庫存基準單位，請先清除換算設定並儲存。'
              : '庫存量、預留量與可用量皆以此單位計算。'
          }}
        </div>
      </el-form-item>

      <el-form-item
        label="品名"
        prop="name"
        for="item-name"
        class="full"
        :error="fieldErrorOf('name')"
      >
        <el-input id="item-name" v-model="form.name" maxlength="200" :disabled="!canEditBasic" />
      </el-form-item>

      <el-form-item for="item-supplier" :error="fieldErrorOf('preferredSupplierId')">
        <template #label>偏好供應商<span class="opt">選填</span></template>
        <el-select
          v-if="canEditSupplier"
          id="item-supplier"
          v-model="form.preferredSupplierId"
          placeholder="未設定"
          filterable
          clearable
          :loading="isLoadingSuppliers"
          style="width: 100%"
          @clear="form.preferredSupplierId = null"
        >
          <el-option
            v-for="s in supplierOptions"
            :key="s.id"
            :label="`${s.supplierCode} ${s.name}`"
            :value="s.id"
          />
        </el-select>
        <el-input v-else id="item-supplier" :model-value="preferredSupplierText(item)" disabled />
        <div class="help">作為建立採購單時的預設供應商，僅能選擇啟用中的供應商。</div>
      </el-form-item>

      <el-form-item for="item-safety-stock">
        <template #label>安全庫存</template>
        <el-input
          id="item-safety-stock"
          :model-value="formatFactor(item?.inventoryPolicy?.safetyStockBaseQty ?? 0)"
          disabled
        />
        <div class="help">由採購主管於詳情頁設定</div>
      </el-form-item>

      <el-form-item class="full">
        <template #label>單位換算<span class="opt">選填</span></template>
        <div class="help top">設定其他單位與庫存基準單位的換算關係，例如：1 箱＝50 支。</div>
        <UnitConversionsEditor
          v-model="form.conversions"
          :units="units"
          :base-unit="form.baseUnit"
          :disabled="isSubmitting || !canEditConversions"
        />
        <div v-if="conversionMessage" class="field-error" role="alert">{{ conversionMessage }}</div>
      </el-form-item>
    </el-form>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <template v-if="item">
        <el-button type="primary" :loading="isSubmitting" @click="save(false)">儲存變更</el-button>
      </template>
      <template v-else>
        <el-button :loading="isSubmitting" @click="save(false)">儲存草稿</el-button>
        <el-button type="primary" :loading="isSubmitting" @click="save(true)">儲存並送審</el-button>
      </template>
    </template>
  </el-drawer>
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

.note {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  margin-top: 4px;
  padding: 12px 14px;
  border-radius: var(--r-lg);
  background: rgba(105, 176, 172, 0.14);
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--ink-2);
}

.note .icon {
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
  font-weight: 600;
}

@media (max-width: 640px) {
  .grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
