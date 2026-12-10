<script setup>
import ReasonDialog from '@/components/ReasonDialog.vue'

// 客戶料號需要填原因的三個對話框：停用、重新啟用、撤銷價格（只負責畫面）。
// 送出由清單頁和詳情頁自己處理。
const openDialog = defineModel('openDialog', { type: String, required: true })

defineProps({
  mapping: { type: Object, default: null },
  priceLabel: { type: String, default: '' }, // 要撤銷的價格，例如「捲 118.00」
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
    title="停用客戶料號"
    :description="`停用後，新訂單將無法選用「${mapping?.customerItemCode ?? ''}」，此料號的所有單位將一併停用；既有訂單與價格歷史均會保留，日後可重新啟用。`"
    confirm-label="確認停用"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('deactivate', $event)"
    @confirm="emit('confirm', 'deactivate', $event)"
  />

  <ReasonDialog
    :open="isOpen('activate')"
    title="重新啟用客戶料號"
    description="啟用後，新訂單即可選用此客戶料號；客戶與公司料號皆須為啟用中。"
    confirm-label="確認啟用"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('activate', $event)"
    @confirm="emit('confirm', 'activate', $event)"
  />

  <ReasonDialog
    :open="isOpen('revoke')"
    title="撤銷價格"
    :description="`撤銷「${priceLabel}」後，此單位的新訂單將改用標準售價；若無標準售價，新訂單將無法送審，直到新價格核准為止。`"
    confirm-label="確認撤銷"
    placeholder="例如：單價輸入錯誤"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('revoke', $event)"
    @confirm="emit('confirm', 'revoke', $event)"
  />
</template>
