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
import { loadMappingPriceData } from '@/utils/mappingPriceData'
import { notify } from '@/utils/notify'

// 客戶料號與價格清單（MDM-03）：GET /api/v1/customer-item-mappings。
// 分頁、搜尋（後端比對客戶料號、公司料號、品名）與狀態篩選都交給後端；分頁籤筆數只查清單（count）。
// 「單位」「未稅單價」「價格審核」三欄：只查這一頁的客戶料號，每個料號各自向後端查生效中與待覆核的價格
// （loadMappingPriceData），一個單位一列；沒有價格查看權限的人不查、也不顯示這三欄。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)
const canViewPrices = authStore.hasPermission('CUSTOMER_PRICE_VIEW')
// 生效中的標準售價：沒有客戶價格時，用來判斷訂單能不能改用標準售價；沒有查看權限就不查
const canViewStandardPrice = authStore.hasPermission('STANDARD_PRICE_VIEW')

const PRICE_COLUMNS = ['unit', 'unitPrice', 'priceReview']
// 看得到價格時的欄寬（欄位多，品名與客戶要留寬一點）
const PRICE_VIEW_WIDTHS = {
  customerItemCode: '12%',
  itemCode: '25%',
  customerName: '23%',
  unit: '6%',
  unitPrice: '10%',
  priceReview: '120px',
  status: '76px',
}

// 沒有新增權限的人不顯示［新增］按鈕
const config = {
  ...customerItemMappingsList,
  minTableWidth: canViewPrices ? '1140px' : '860px',
  columns: customerItemMappingsList.columns
    .filter((c) => canViewPrices || !PRICE_COLUMNS.includes(c.key))
    .map((c) => (canViewPrices ? { ...c, width: PRICE_VIEW_WIDTHS[c.key] } : c)),
  primaryAction: authStore.hasPermission('CUSTOMER_ITEM_MAPPING_CREATE')
    ? customerItemMappingsList.primaryAction
    : null,
  rowMenu: (row) => customerItemMappingMenuItems(row, authStore),
}

async function loadMappings(params) {
  const page = await fetchCustomerItemMappings(params)
  if (!canViewPrices || !page.content.length) {
    return { ...page, content: page.content.flatMap((m) => toMappingRows(m, [], [])) }
  }
  const [units, priceData] = await Promise.all([
    fetchUnits(),
    loadMappingPriceData(
      page.content,
      fetchCustomerPrices,
      canViewStandardPrice ? fetchStandardPrices : null,
    ),
  ])
  return {
    ...page,
    content: priceData.flatMap(({ mapping, prices, standardPrices }) =>
      toMappingRows(mapping, prices, units, standardPrices).map((row) => ({
        ...row,
        unitPrice: row.unitPrice ?? row.pendingPrice ?? null,
      })),
    ),
  }
}

// 新增對話框的選項：僅能選擇已啟用的客戶與公司料號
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
    notify.error(`${saved.customerItemCode} 已儲存為草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.customerItemCode} 已建立並送審`)
  } else {
    notify.success(`${saved.customerItemCode} 已儲存為草稿`)
  }
  router.push({ name: 'customerItemMappingDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage
    ref="listPage"
    class="mapping-list"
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

<style scoped>
/* 公司料號下面的品名、客戶名稱太長時顯示「…」，不把整列撐高 */
.mapping-list :deep(.table td:nth-child(2) .sub),
.mapping-list :deep(.table td:nth-child(3) > div:first-child) {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>
