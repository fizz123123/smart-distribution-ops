<script setup>
import { ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import {
  activateCustomer,
  deactivateCustomer,
  fetchCustomers,
  submitCustomer,
} from '@/api/customers'
import ListPage from '@/components/ListPage.vue'
import CustomerFormDialog from '@/components/customers/CustomerFormDialog.vue'
import CustomerReasonDialogs from '@/components/customers/CustomerReasonDialogs.vue'
import { customerMenuItems, customersList, toCustomerRow } from '@/config/customers'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 客戶清單（MDM-01）：GET /api/v1/customers。
// 一次取回（最多 100 筆），篩選與搜尋（編號、名稱、統編）由前端處理。
// 點客戶編號進入詳情；「⋯」選單的規則和詳情頁共用 customerActions。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)

// 沒有新增權限的人不顯示［新增］按鈕
const config = {
  ...customersList,
  primaryAction: authStore.hasPermission('CUSTOMER_CREATE') ? customersList.primaryAction : null,
  rowMenu: (row) => customerMenuItems(row, authStore),
}

async function loadCustomers() {
  const page = await fetchCustomers({ page: 0, size: 100 })
  return { ...page, content: page.content.map(toCustomerRow) }
}

// 需要原因的操作：停用、重新啟用（付款條件只在詳情頁）
const openDialog = ref('') // deactivate、activate
const target = shallowRef(null) // 選單點的那一列
const paymentTerm = ref('DUE_0')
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
  if (key === 'edit') return formDialog.value.openEdit(row)
  if (key === 'submit') {
    await run(
      () => submitCustomer(row.id, { version: row.version }),
      `${row.customerCode} 已送審，等待業務主管核准`,
    )
    if (commandError.value) notify.error(commandError.value.message)
    return
  }
  target.value = row
  commandError.value = null
  openDialog.value = key
}

function handleConfirm(name, reason) {
  const c = target.value
  if (name === 'deactivate') {
    run(() => deactivateCustomer(c.id, { reason, version: c.version }), '客戶已停用')
  } else if (name === 'activate') {
    run(() => activateCustomer(c.id, { reason, version: c.version }), '客戶已重新啟用')
  }
}

// 新增成功後直接進入詳情頁；編輯成功留在清單並重新載入
function handleSaved(saved, { created, submitted, submitFailure }) {
  if (!created) {
    notify.success('客戶資料已更新')
    listPage.value?.reload()
    return
  }
  if (submitFailure) {
    notify.error(`${saved.customerCode} 已存成草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.customerCode} 已建立並送審`)
  } else {
    notify.success(`${saved.customerCode} 已存成草稿`)
  }
  router.push({ name: 'customerDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadCustomers"
    @primary="formDialog.openCreate()"
    @menu-select="handleMenu"
  />
  <CustomerFormDialog ref="formDialog" @saved="handleSaved" />
  <CustomerReasonDialogs
    v-model:open-dialog="openDialog"
    v-model:payment-term="paymentTerm"
    :customer="target"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="handleConfirm"
  />
</template>
