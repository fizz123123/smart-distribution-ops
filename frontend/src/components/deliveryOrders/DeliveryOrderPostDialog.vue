<script setup>
import { computed, ref, shallowRef } from 'vue'

import { postDeliveryOrder } from '@/api/deliveryOrders'
import AppIcon from '@/components/AppIcon.vue'
import { todayDate } from '@/utils/format'

// 出貨過帳對話框（WH-03，倉管）。父元件用 ref 呼叫 open(deliveryOrder)，成功後收到 saved 事件。
// 貨和出貨單交給司機時過帳：實際出貨日預設今天，可以補填以前的日期，不能選未來（後端規則，D-070）。
// 過帳後扣庫存、建立應收草稿，不能作廢，所以對話框本身就是確認。
const emit = defineEmits(['saved'])

const isOpen = ref(false)
const deliveryOrder = shallowRef(null)
const shipmentDate = ref('')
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

function openDialog(value) {
  deliveryOrder.value = value
  shipmentDate.value = todayDate()
  error.value = null
  isOpen.value = true
}

async function submit() {
  if (!shipmentDate.value) return
  isSubmitting.value = true
  error.value = null
  try {
    const saved = await postDeliveryOrder(deliveryOrder.value.id, {
      actualShipmentDate: shipmentDate.value,
      version: deliveryOrder.value.version,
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
    width="480px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        出貨過帳
        <span class="mono code">{{ deliveryOrder?.doNumber }}</span>
      </h2>
    </template>

    <label class="field">
      <span class="label">實際出貨日</span>
      <el-date-picker
        v-model="shipmentDate"
        type="date"
        value-format="YYYY-MM-DD"
        :clearable="false"
        :disabled="isSubmitting"
        :disabled-date="isFutureDate"
        aria-label="實際出貨日"
        class="date"
      />
      <span class="help">貨物交付司機的日期；可補登過去日期，不可選擇未來日期。</span>
    </label>

    <p class="notice danger" role="note">
      <AppIcon
        name="alert"
        :size="15"
      />過帳後將扣減庫存並產生應收帳款，且無法作廢。請確認貨物與出貨單已交付司機。
    </p>

    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="submit">確認過帳</el-button>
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

.field {
  display: grid;
  gap: 6px;
}

.label {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}

.date {
  width: 180px;
}

.help {
  font-size: 14px;
  color: var(--ink-3);
}

.notice {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 16px;
  font-size: 14.5px;
  line-height: 1.5;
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
