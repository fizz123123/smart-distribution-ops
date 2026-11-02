<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import {
  createCustomerItemMapping,
  submitCustomerItemMapping,
  updateCustomerItemMapping,
} from '@/api/customerItemMappings'
import AppIcon from '@/components/AppIcon.vue'

// 新增／編輯客戶料號對話框（MDM-03）。父元件用 ref 呼叫 openCreate()／openEdit(mapping)，儲存成功後收到 saved 事件。
// 只有草稿與退回可以編輯；啟用後三個欄位都鎖定。新增時可以「儲存並送審」：先建立，再送審（兩支 API）。
const props = defineProps({
  customers: { type: Array, default: () => [] }, // 已啟用的客戶
  items: { type: Array, default: () => [] }, // 已啟用的公司料號
})

const emit = defineEmits(['saved'])

const emptyForm = () => ({ customerId: null, companyItemId: null, customerItemCode: '' })

const isOpen = ref(false)
const mapping = shallowRef(null) // null＝新增；有值＝編輯
const formRef = ref(null)
const form = reactive(emptyForm())
const isSubmitting = ref(false)
const error = shallowRef(null)

// 編輯時原本選的客戶或公司料號可能已停用，不在選項裡，補上才顯示得出名稱
const withCurrent = (options, current) =>
  current && !options.some((o) => o.id === current.id) ? [current, ...options] : options
const customerOptions = computed(() => withCurrent(props.customers, mapping.value?.customer))
const itemOptions = computed(() => withCurrent(props.items, mapping.value?.companyItem))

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
  customerId: [{ required: true, message: '請選擇客戶', trigger: 'change' }],
  companyItemId: [{ required: true, message: '請選擇公司料號', trigger: 'change' }],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

function openCreate() {
  mapping.value = null
  Object.assign(form, emptyForm())
  error.value = null
  isOpen.value = true
}

function openEdit(target) {
  mapping.value = target
  Object.assign(form, {
    customerId: target.customer.id,
    companyItemId: target.companyItem.id,
    customerItemCode: target.customerItemCode ?? '',
  })
  error.value = null
  isOpen.value = true
}

// 客戶料號選填，空白送 null，後端會以公司料號代入
const payload = () => ({
  customerId: form.customerId,
  companyItemId: form.companyItemId,
  customerItemCode: form.customerItemCode.trim() || null,
})

async function save(submitAfterSave) {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return

  isSubmitting.value = true
  error.value = null
  const created = !mapping.value
  let saved
  try {
    saved = created
      ? await createCustomerItemMapping(payload())
      : await updateCustomerItemMapping(mapping.value.id, {
          ...payload(),
          version: mapping.value.version,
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
      saved = await submitCustomerItemMapping(saved.id, { version: saved.version })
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
    width="600px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        {{ mapping ? '編輯客戶料號' : '新增客戶料號' }}
        <span v-if="mapping" class="mono code">{{ mapping.customerItemCode }}</span>
      </h2>
      <p class="lead">
        {{
          mapping
            ? '修改完成後請送審，經業務主管核准後生效。'
            : '先存成草稿，送審並經業務主管核准後，才能設定價格並在訂單中使用。'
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
        for="mapping-customer"
        class="full"
        :error="fieldErrorOf('customerId')"
      >
        <el-select
          id="mapping-customer"
          v-model="form.customerId"
          filterable
          placeholder="搜尋客戶編號或名稱"
          style="width: 100%"
        >
          <el-option
            v-for="c in customerOptions"
            :key="c.id"
            :label="`${c.customerCode} ${c.name}`"
            :value="c.id"
          />
        </el-select>
        <div class="help">只能選已啟用的客戶</div>
      </el-form-item>

      <el-form-item
        label="公司料號"
        prop="companyItemId"
        for="mapping-item"
        class="full"
        :error="fieldErrorOf('companyItemId')"
      >
        <el-select
          id="mapping-item"
          v-model="form.companyItemId"
          filterable
          placeholder="搜尋公司料號或品名"
          style="width: 100%"
        >
          <el-option
            v-for="i in itemOptions"
            :key="i.id"
            :label="`${i.itemCode} ${i.name}`"
            :value="i.id"
          />
        </el-select>
        <div class="help">只能選已啟用的商品</div>
      </el-form-item>

      <el-form-item
        prop="customerItemCode"
        for="mapping-code"
        class="full"
        :error="fieldErrorOf('customerItemCode')"
      >
        <template #label>客戶料號<span class="opt">選填</span></template>
        <el-input
          id="mapping-code"
          v-model="form.customerItemCode"
          maxlength="50"
          placeholder="客戶自己的料號，例如 DC-PIPE-50"
          class="mono"
        />
        <div class="help">客戶沒有自己的料號時可以不填，系統會使用公司料號。</div>
      </el-form-item>
    </el-form>

    <p v-if="!mapping" class="note" role="note">
      <AppIcon name="info" :size="16" />
      <span>客戶料號啟用後就不能修改；如需更正，請停用後重新建立。</span>
    </p>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
      <span v-if="error.traceId" class="mono">（追蹤碼 {{ error.traceId }}）</span>
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <template v-if="mapping">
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

.help {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--ink-3);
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
