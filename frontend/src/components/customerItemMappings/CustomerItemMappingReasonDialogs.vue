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
    :description="`停用後，新訂單不能選用「${mapping?.customerItemCode ?? ''}」，這個料號的所有單位都會一起停用；舊訂單與價格歷史都會保留。之後可以重新啟用。`"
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
    description="啟用後新訂單就能選用這個客戶料號；客戶與公司料號都必須是啟用中。"
    confirm-label="確認啟用"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('activate', $event)"
    @confirm="emit('confirm', 'activate', $event)"
  />

  <ReasonDialog
    :open="isOpen('revoke')"
    title="撤銷價格"
    :description="`撤銷「${priceLabel}」後，這個單位的新訂單改用標準售價；也沒有標準售價時，新訂單無法送審，直到新價格核准。`"
    confirm-label="確認撤銷"
    placeholder="例如 單價少打一個 0"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('revoke', $event)"
    @confirm="emit('confirm', 'revoke', $event)"
  />
</template>
