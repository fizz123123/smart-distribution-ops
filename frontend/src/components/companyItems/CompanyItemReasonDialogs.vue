<script setup>
import ReasonDialog from '@/components/ReasonDialog.vue'
import { unitLabel } from '@/config/companyItems'

// 商品需要填原因的對話框：停用、重新啟用、修改安全庫存、撤銷標準售價（只負責畫面）。
// 送出由清單頁和詳情頁自己處理。
const openDialog = defineModel('openDialog', { type: String, required: true })
const safetyStockQty = defineModel('safetyStockQty', { type: Number, required: true })

defineProps({
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name }]
  item: { type: Object, default: null },
  priceLabel: { type: String, default: '' }, // 要撤銷的標準售價，例如「捲 118.00」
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
    title="停用商品"
    :description="`停用後，新的訂單與採購單將無法選用「${item?.name ?? ''}」；既有單據與歷史資料均會保留，日後可重新啟用。`"
    confirm-label="確認停用"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('deactivate', $event)"
    @confirm="emit('confirm', 'deactivate', $event)"
  />

  <ReasonDialog
    :open="isOpen('activate')"
    title="重新啟用商品"
    description="啟用後，新的訂單與採購單即可選用此商品。"
    confirm-label="確認啟用"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('activate', $event)"
    @confirm="emit('confirm', 'activate', $event)"
  />

  <ReasonDialog
    :open="isOpen('revokePrice')"
    title="撤銷標準售價"
    :description="`撤銷「${priceLabel}」後，沒有客戶價格的新訂單將無法再使用此價格，須待新的標準售價核准後才能送審；已核准的訂單不受影響。`"
    confirm-label="確認撤銷"
    placeholder="例如：單價輸入錯誤"
    danger
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('revokePrice', $event)"
    @confirm="emit('confirm', 'revokePrice', $event)"
  />

  <ReasonDialog
    :open="isOpen('safetyStock')"
    title="修改安全庫存"
    description="修改前後的內容與原因將記錄於異動紀錄。"
    confirm-label="儲存安全庫存"
    :is-submitting="isSubmitting"
    :error="error"
    @update:open="setOpen('safetyStock', $event)"
    @confirm="emit('confirm', 'safetyStock', $event)"
  >
    <el-form label-position="top">
      <el-form-item for="safety-stock-input">
        <template #label>安全庫存（{{ unitLabel(units, item?.baseUnit) }}）</template>
        <el-input-number
          id="safety-stock-input"
          v-model="safetyStockQty"
          :min="0"
          :controls="false"
          style="width: 100%"
        />
        <div class="help">以庫存基準單位計算，最多 3 位小數。</div>
      </el-form-item>
    </el-form>
  </ReasonDialog>
</template>

<style scoped>
.help {
  width: 100%;
  margin-top: 4px;
  font-size: 13px;
  color: var(--ink-3);
}
</style>
