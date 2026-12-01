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
import { cancellableLines } from '@/config/salesOrders'

// 申請餘量取消對話框（SAL-03）。一律取消整張訂單的全部未出貨數量，只填原因；父元件用 ref 呼叫 open()。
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
const lines = ref([])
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

function openDialog() {
  form.reason = statusOf('DRAFT')?.reason ?? ''
  lines.value = cancellableLines(props.order, props.units)
  error.value = null
  isOpen.value = true
}

const payload = () => ({
  reason: form.reason.trim(),
  lines: lines.value.map((l) => ({ salesOrderLineId: l.id, quantity: l.cancellable })),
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
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return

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
    width="680px"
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
      <AppIcon name="info" :size="15" />這張訂單所有未出貨的數量都會取消，核准後訂單結案。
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
            <th scope="col" class="num">已取消</th>
            <th scope="col" class="num">本次取消</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="l in lines" :key="l.id">
            <td class="mono">{{ l.lineNo }}</td>
            <td class="mono">{{ l.customerItemCode }}</td>
            <td class="num mono">{{ formatFactor(l.quantity) }}</td>
            <td class="num mono">{{ formatFactor(l.shipped) }}</td>
            <td class="num mono">{{ formatFactor(l.cancelled) }}</td>
            <td class="num mono total">
              {{ formatFactor(l.cancellable) }} {{ unitLabel(units, l.unit) }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>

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
      <span v-if="error.traceId" class="mono">（追蹤碼 {{ error.traceId }}）</span>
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

.lines .total {
  font-weight: 600;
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
