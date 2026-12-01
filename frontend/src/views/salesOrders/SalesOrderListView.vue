<script setup>
import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import { fetchCustomers } from '@/api/customers'
import { cancelSalesOrder, fetchSalesOrders, submitSalesOrder } from '@/api/salesOrders'
import { fetchUnits } from '@/api/units'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ListPage from '@/components/ListPage.vue'
import SalesOrderFormDialog from '@/components/salesOrders/SalesOrderFormDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { salesOrderMenuItems, salesOrdersList, toSalesOrderRow } from '@/config/salesOrders'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 銷售訂單清單（SAL-01）：GET /api/v1/sales-orders。
// 一次取回（最多 100 筆），篩選與搜尋（SO 編號、客戶單號、客戶）由前端處理。
// 點 SO 編號進入詳情；「⋯」選單只放送審與放棄，編輯在詳情頁做。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)

// 沒有建立訂單權限的人不顯示［新增］按鈕
const config = {
  ...salesOrdersList,
  primaryAction: authStore.hasPermission('SO_CREATE') ? salesOrdersList.primaryAction : null,
  rowMenu: (row) => salesOrderMenuItems(row, authStore),
}

async function loadSalesOrders() {
  const page = await fetchSalesOrders({ page: 0, size: 100 })
  return { ...page, content: page.content.map(toSalesOrderRow) }
}

// 新增對話框的選項：只能選已啟用的客戶
const { data: customerPage } = useAsync(() =>
  fetchCustomers({ status: 'ACTIVE', page: 0, size: 100 }),
)
const { data: units } = useAsync(fetchUnits)
const customers = computed(() => customerPage.value?.content ?? [])

// 放棄草稿要先確認
const openDialog = ref('') // cancel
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
      () => submitSalesOrder(row.id, { version: row.version }),
      `${row.soNumber} 已送審，等待業務主管核准`,
    )
    if (commandError.value) notify.error(commandError.value.message)
    return
  }
  target.value = row
  commandError.value = null
  openDialog.value = key
}

function confirmCancel() {
  const o = target.value
  run(() => cancelSalesOrder(o.id, { version: o.version }), `${o.soNumber} 草稿已放棄`)
}

// 新增成功後直接進入詳情頁
function handleSaved(saved, { submitted, submitFailure }) {
  if (submitFailure) {
    notify.error(`${saved.soNumber} 已存成草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.soNumber} 已建立並送審`)
  } else {
    notify.success(`${saved.soNumber} 已存成草稿`)
  }
  router.push({ name: 'salesOrderDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadSalesOrders"
    @primary="formDialog.openCreate()"
    @menu-select="handleMenu"
  />
  <SalesOrderFormDialog
    ref="formDialog"
    :customers="customers"
    :units="units ?? []"
    @saved="handleSaved"
  />
  <ConfirmDialog
    :open="openDialog === 'cancel'"
    title="放棄草稿"
    :description="`放棄後「${target?.soNumber ?? ''}」會變成已放棄，不能再修改或送審；資料會保留在「已放棄」分頁。`"
    confirm-label="確認放棄"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancel' : ''"
    @confirm="confirmCancel"
  />
</template>
