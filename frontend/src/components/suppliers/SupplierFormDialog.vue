<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { createSupplier, submitSupplier, updateSupplier } from '@/api/suppliers'
import AppIcon from '@/components/AppIcon.vue'

// 新增／編輯供應商對話框（MDM-04）。父元件用 ref 呼叫 openCreate()／openEdit(supplier)，儲存成功後收到 saved 事件。
// 新增時可以「儲存並送審」：先建立，再送審（兩支 API）。
const emit = defineEmits(['saved'])

const emptyForm = () => ({
  name: '',
  taxId: '',
  contactName: '',
  phone: '',
  email: '',
  address: '',
})

const isOpen = ref(false)
const supplier = shallowRef(null) // null＝新增；有值＝編輯
const formRef = ref(null)
const form = reactive(emptyForm())
const isSubmitting = ref(false)
const error = shallowRef(null)

// 啟用中的供應商：名稱與統編鎖定，只能改聯絡資料（後端 MASTER_DATA_IDENTITY_LOCKED）
const isIdentityLocked = computed(() => supplier.value?.status === 'ACTIVE')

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
  name: [{ required: true, message: '請輸入供應商名稱', trigger: 'blur' }],
  taxId: [
    { pattern: /^\d{8}$/, message: '統一編號是 8 碼數字；沒有統一編號可以不填', trigger: 'blur' },
  ],
  email: [{ type: 'email', message: 'Email 格式不正確', trigger: 'blur' }],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

// 後端規定空的欄位送 null（代表清空），不送空字串
const orNull = (value) => value.trim() || null

function openCreate() {
  supplier.value = null
  Object.assign(form, emptyForm())
  error.value = null
  isOpen.value = true
}

function openEdit(target) {
  supplier.value = target
  Object.assign(form, {
    name: target.name ?? '',
    taxId: target.taxId ?? '',
    contactName: target.contactName ?? '',
    phone: target.phone ?? '',
    email: target.email ?? '',
    address: target.address ?? '',
  })
  error.value = null
  isOpen.value = true
}

const payload = () => ({
  name: form.name.trim(),
  taxId: orNull(form.taxId),
  contactName: orNull(form.contactName),
  phone: orNull(form.phone),
  email: orNull(form.email),
  address: orNull(form.address),
})

async function save(submitAfterSave) {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return

  isSubmitting.value = true
  error.value = null
  const created = !supplier.value
  let saved
  try {
    saved = created
      ? await createSupplier(payload())
      : await updateSupplier(supplier.value.id, { ...payload(), version: supplier.value.version })
  } catch (e) {
    error.value = e
    isSubmitting.value = false
    return
  }

  // 已經存好了；送審失敗時不留在對話框，避免再按一次又建立一筆
  let submitFailure = null
  if (submitAfterSave) {
    try {
      saved = await submitSupplier(saved.id, { version: saved.version })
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
        {{ supplier ? '編輯供應商' : '新增供應商' }}
        <span v-if="supplier" class="mono code">{{ supplier.supplierCode }}</span>
      </h2>
      <p class="lead">
        {{
          supplier
            ? '修改後會寫入異動紀錄，保存修改前後的值。'
            : '先存成草稿，送審並經採購主管核准後，才能在採購單中選用這位供應商。'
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
        label="名稱"
        prop="name"
        for="supplier-name"
        class="full"
        :error="fieldErrorOf('name')"
      >
        <el-input
          id="supplier-name"
          v-model="form.name"
          maxlength="100"
          placeholder="公司或個人名稱"
          :disabled="isIdentityLocked"
        />
      </el-form-item>

      <el-form-item prop="taxId" for="supplier-tax-id" :error="fieldErrorOf('taxId')">
        <template #label>統一編號<span class="opt">選填</span></template>
        <el-input
          id="supplier-tax-id"
          v-model="form.taxId"
          inputmode="numeric"
          maxlength="8"
          placeholder="8 碼數字"
          :disabled="isIdentityLocked"
        />
        <div class="help">沒有統一編號可以不填</div>
      </el-form-item>

      <el-form-item prop="contactName" for="supplier-contact" :error="fieldErrorOf('contactName')">
        <template #label>聯絡人<span class="opt">選填</span></template>
        <el-input
          id="supplier-contact"
          v-model="form.contactName"
          maxlength="50"
          placeholder="例如 王先生"
        />
      </el-form-item>

      <el-form-item prop="phone" for="supplier-phone" :error="fieldErrorOf('phone')">
        <template #label>電話<span class="opt">選填</span></template>
        <el-input
          id="supplier-phone"
          v-model="form.phone"
          type="tel"
          maxlength="30"
          placeholder="例如 05-2233-4455"
        />
      </el-form-item>

      <el-form-item prop="email" for="supplier-email" :error="fieldErrorOf('email')">
        <template #label>Email<span class="opt">選填</span></template>
        <el-input
          id="supplier-email"
          v-model="form.email"
          type="email"
          maxlength="254"
          placeholder="name@company.com"
        />
      </el-form-item>

      <el-form-item
        prop="address"
        for="supplier-address"
        class="full"
        :error="fieldErrorOf('address')"
      >
        <template #label>地址<span class="opt">選填</span></template>
        <el-input
          id="supplier-address"
          v-model="form.address"
          maxlength="200"
          placeholder="縣市、區、路名與門牌"
        />
      </el-form-item>
    </el-form>

    <p v-if="isIdentityLocked" class="note" role="note">
      <AppIcon name="info" :size="16" />
      <span>供應商已啟用，名稱與統一編號不能修改；聯絡人、電話、Email、地址可以直接修改。</span>
    </p>
    <p v-else-if="!supplier" class="note" role="note">
      <AppIcon name="info" :size="16" />
      <span>供應商編號會在儲存後由系統產生。</span>
    </p>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
      <span v-if="error.traceId" class="mono">（追蹤碼 {{ error.traceId }}）</span>
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <template v-if="supplier">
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
