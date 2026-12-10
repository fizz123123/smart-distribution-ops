<script setup>
import ReasonDialog from '@/components/ReasonDialog.vue'

// 供應商需要填原因的兩個對話框：停用、重新啟用（只負責畫面）。
// 送出由清單頁和詳情頁自己處理。
const openDialog = defineModel('openDialog', { type: String, required: true })

defineProps({
  supplier: { type: Object, default: null },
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
    title="停用供應商"
    :description="`停用後，新採購單將無法選用「${supplier?.name ?? ''}」；既有採購單與歷史資料均會保留，日後可重新啟用。`"
    confirm-label="確認停用"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('deactivate', $event)"
    @confirm="emit('confirm', 'deactivate', $event)"
  />

  <ReasonDialog
    :open="isOpen('activate')"
    title="重新啟用供應商"
    description="系統將重新檢查資料是否重複；啟用後，新採購單即可選用此供應商。"
    confirm-label="確認啟用"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('activate', $event)"
    @confirm="emit('confirm', 'activate', $event)"
  />
</template>
