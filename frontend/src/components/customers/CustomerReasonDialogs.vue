<script setup>
import ReasonDialog from '@/components/ReasonDialog.vue'
import { paymentTermOptions } from '@/config/customers'

// 客戶需要填原因的三個對話框：停用、重新啟用、修改付款條件（只負責畫面）。
// 送出由清單頁和詳情頁自己處理。
const openDialog = defineModel('openDialog', { type: String, required: true })
const paymentTerm = defineModel('paymentTerm', { type: String, required: true })

defineProps({
  customer: { type: Object, default: null },
  isSubmitting: { type: Boolean, default: false },
  error: { type: Object, default: null },
})

const emit = defineEmits(['confirm'])

const isOpen = (name) => openDialog.value === name
const setOpen = (name, open) => (openDialog.value = open ? name : '')
</script>

<template>
  <ReasonDialog
    :open="isOpen('deactivate')"
    title="停用客戶"
    :description="`停用後，新訂單將無法選用「${customer?.name ?? ''}」；既有訂單與歷史資料均會保留，日後可重新啟用。`"
    confirm-label="確認停用"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('deactivate', $event)"
    @confirm="emit('confirm', 'deactivate', $event)"
  />

  <ReasonDialog
    :open="isOpen('activate')"
    title="重新啟用客戶"
    description="系統將重新檢查資料是否重複；啟用後，新訂單即可選用此客戶。"
    confirm-label="確認啟用"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('activate', $event)"
    @confirm="emit('confirm', 'activate', $event)"
  />

  <ReasonDialog
    :open="isOpen('paymentTerm')"
    title="修改付款條件"
    description="修改前後的內容與原因將記錄於異動紀錄；已送審的訂單不受影響。"
    confirm-label="儲存付款條件"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('paymentTerm', $event)"
    @confirm="emit('confirm', 'paymentTerm', $event)"
  >
    <el-form label-position="top">
      <el-form-item label="付款條件" for="payment-term-select">
        <el-select id="payment-term-select" v-model="paymentTerm" style="width: 100%">
          <el-option
            v-for="o in paymentTermOptions"
            :key="o.value"
            :label="o.label"
            :value="o.value"
          />
        </el-select>
      </el-form-item>
    </el-form>
  </ReasonDialog>
</template>
