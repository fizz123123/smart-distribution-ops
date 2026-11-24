<script setup>
import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import { fetchCompanyItems } from '@/api/companyItems'
import {
  activateCustomerItemMapping,
  deactivateCustomerItemMapping,
  fetchCustomerItemMappings,
  submitCustomerItemMapping,
} from '@/api/customerItemMappings'
import { fetchCustomerPrices } from '@/api/customerPrices'
import { fetchCustomers } from '@/api/customers'
import { fetchStandardPrices } from '@/api/standardPrices'
import { fetchUnits } from '@/api/units'
import ListPage from '@/components/ListPage.vue'
import CustomerItemMappingFormDialog from '@/components/customerItemMappings/CustomerItemMappingFormDialog.vue'
import CustomerItemMappingReasonDialogs from '@/components/customerItemMappings/CustomerItemMappingReasonDialogs.vue'
import { useAsync } from '@/composables/useAsync'
import {
  customerItemMappingMenuItems,
  customerItemMappingsList,
  toMappingRows,
} from '@/config/customerItemMappings'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 客戶料號與價格清單（MDM-03）：GET /api/v1/customer-item-mappings。
// 分頁、搜尋（後端比對客戶料號、公司料號、品名）與狀態篩選都交給後端；分頁籤筆數只查清單（count）。
// 「單位」「未稅單價」「價格審核」三欄：另外取回生效中與待覆核的價格，由前端對到每一筆客戶料號，一個單位一列。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)

// 沒有新增權限的人不顯示［新增］按鈕
const config = {
  ...customerItemMappingsList,
  primaryAction: authStore.hasPermission('CUSTOMER_ITEM_MAPPING_CREATE')
    ? customerItemMappingsList.primaryAction
    : null,
  rowMenu: (row) => customerItemMappingMenuItems(row, authStore),
}

// 生效中的標準售價：沒有客戶價格時，用來判斷訂單能不能改用標準售價；沒有查看權限就不查
const canViewStandardPrice = authStore.hasPermission('STANDARD_PRICE_VIEW')

async function loadMappings(params) {
  const [page, active, pending, units, standard] = await Promise.all([
    fetchCustomerItemMappings(params),
    fetchCustomerPrices({ status: 'ACTIVE', page: 0, size: 100 }),
    fetchCustomerPrices({ status: 'PENDING_REVIEW', page: 0, size: 100 }),
    fetchUnits(),
    canViewStandardPrice ? fetchStandardPrices({ status: 'ACTIVE', page: 0, size: 100 }) : null,
  ])
  const prices = [...active.content, ...pending.content]
  const standardPrices = standard?.content ?? null
  return {
    ...page,
    content: page.content.flatMap((m) => toMappingRows(m, prices, units, standardPrices)),
  }
}

// 新增對話框的選項：只能選已啟用的客戶與公司料號
const { data: customerPage } = useAsync(() =>
  fetchCustomers({ status: 'ACTIVE', page: 0, size: 100 }),
)
const { data: itemPage } = useAsync(() =>
  fetchCompanyItems({ status: 'ACTIVE', page: 0, size: 100 }),
)
const customers = computed(() => customerPage.value?.content ?? [])
const items = computed(() => itemPage.value?.content ?? [])

// 需要原因的操作：停用、重新啟用
const openDialog = ref('') // deactivate、activate
const target = shallowRef(null) // 選單點的那一列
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
      () => submitCustomerItemMapping(row.id, { version: row.version }),
      `${row.customerItemCode} 已送審，等待業務主管核准`,
    )
    if (commandError.value) notify.error(commandError.value.message)
    return
  }
  target.value = row
  commandError.value = null
  openDialog.value = key
}

function handleConfirm(name, reason) {
  const m = target.value
  if (name === 'deactivate') {
    run(() => deactivateCustomerItemMapping(m.id, { reason, version: m.version }), '客戶料號已停用')
  } else if (name === 'activate') {
    run(
      () => activateCustomerItemMapping(m.id, { reason, version: m.version }),
      '客戶料號已重新啟用',
    )
  }
}

// 新增成功後直接進入詳情頁；編輯成功留在清單並重新載入
function handleSaved(saved, { created, submitted, submitFailure }) {
  if (!created) {
    notify.success('客戶料號已更新')
    listPage.value?.reload()
    return
  }
  if (submitFailure) {
    notify.error(`${saved.customerItemCode} 已存成草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.customerItemCode} 已建立並送審`)
  } else {
    notify.success(`${saved.customerItemCode} 已存成草稿`)
  }
  router.push({ name: 'customerItemMappingDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadMappings"
    :count="fetchCustomerItemMappings"
    @primary="formDialog.openCreate()"
    @menu-select="handleMenu"
  />
  <CustomerItemMappingFormDialog
    ref="formDialog"
    :customers="customers"
    :items="items"
    @saved="handleSaved"
  />
  <CustomerItemMappingReasonDialogs
    v-model:open-dialog="openDialog"
    :mapping="target"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="handleConfirm"
  />
</template>
