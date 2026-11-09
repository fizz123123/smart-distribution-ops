<script setup>
import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import {
  cancelPurchaseOrderDraft,
  fetchPurchaseOrders,
  submitPurchaseOrder,
} from '@/api/purchaseOrders'
import { fetchSuppliers } from '@/api/suppliers'
import { fetchUnits } from '@/api/units'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ListPage from '@/components/ListPage.vue'
import PurchaseOrderFormDialog from '@/components/purchaseOrders/PurchaseOrderFormDialog.vue'
import { useAsync } from '@/composables/useAsync'
import {
  purchaseOrderMenuItems,
  purchaseOrdersList,
  toPurchaseOrderRow,
} from '@/config/purchaseOrders'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 採購單清單（PUR-01）：GET /api/v1/purchase-orders。
// 一次取回（最多 100 筆），篩選與搜尋（PO 編號、供應商、建立人）由前端處理。
// 點 PO 編號進入詳情；「⋯」選單只放送審與放棄草稿，編輯在詳情頁做。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)

// 沒有建立採購單權限的人不顯示［新增］按鈕
const config = {
  ...purchaseOrdersList,
  primaryAction: authStore.hasPermission('PO_CREATE') ? '新增採購單' : null,
  rowMenu: (row) => purchaseOrderMenuItems(row, authStore),
}

// 新增對話框的選項：只能選已啟用的供應商
const { data: supplierPage } = useAsync(() =>
  fetchSuppliers({ status: 'ACTIVE', page: 0, size: 100 }),
)
const { data: units } = useAsync(fetchUnits)
const suppliers = computed(() => supplierPage.value?.content ?? [])

async function loadPurchaseOrders() {
  const page = await fetchPurchaseOrders({ page: 0, size: 100 })
  return { ...page, content: page.content.map(toPurchaseOrderRow) }
}

// 放棄草稿要先確認
const openDialog = ref('') // cancelDraft
const target = shallowRef(null)
const isSubmitting = ref(false)
const commandError = shallowRef(null)

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    await command()
    openDialog.value = ''
    notify.success(message)
    listPage.value?.reload()
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

async function handleMenu(key, row) {
  if (key === 'submit') {
    await run(
      () => submitPurchaseOrder(row.id, { version: row.version }),
      `${row.poNumber} 已送審，等待採購主管核准`,
    )
    if (commandError.value) notify.error(commandError.value.message)
    return
  }
  target.value = row
  commandError.value = null
  openDialog.value = key
}

// 新增成功後直接進入詳情頁
function handleSaved(saved, { submitted, submitFailure }) {
  if (submitFailure) {
    notify.error(`${saved.poNumber} 已存成草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.poNumber} 已建立並送審`)
  } else {
    notify.success(`${saved.poNumber} 已存成草稿`)
  }
  router.push({ name: 'purchaseOrderDetail', params: { id: saved.id } })
}

function confirmCancelDraft() {
  const po = target.value
  run(() => cancelPurchaseOrderDraft(po.id, { version: po.version }), `${po.poNumber} 草稿已放棄`)
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadPurchaseOrders"
    @primary="formDialog.openCreate()"
    @menu-select="handleMenu"
  />
  <PurchaseOrderFormDialog
    ref="formDialog"
    :suppliers="suppliers"
    :units="units ?? []"
    @saved="handleSaved"
  />
  <ConfirmDialog
    :open="openDialog === 'cancelDraft'"
    title="放棄草稿"
    :description="`放棄後「${target?.poNumber ?? ''}」會變成已取消，不能再修改或送審；關聯訂單的數量會回到尚待規劃。`"
    confirm-label="確認放棄"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancelDraft' : ''"
    @confirm="confirmCancelDraft"
  />
</template>
