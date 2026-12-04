<script setup>
import { ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import {
  activateCompanyItem,
  deactivateCompanyItem,
  fetchCompanyItems,
  submitCompanyItem,
} from '@/api/companyItems'
import { fetchUnits } from '@/api/units'
import ListPage from '@/components/ListPage.vue'
import CompanyItemFormDialog from '@/components/companyItems/CompanyItemFormDialog.vue'
import CompanyItemReasonDialogs from '@/components/companyItems/CompanyItemReasonDialogs.vue'
import { companyItemMenuItems, companyItemsList, toCompanyItemRow } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 商品清單（MDM-02）：GET /api/v1/company-items。
// 分頁、搜尋（後端比對料號、品名）與狀態篩選都交給後端；分頁籤筆數只查清單（count）。
// 點公司料號進入詳情；編輯與單位換算在詳情頁做，每一列的操作按鈕只放送審、停用、重新啟用。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)
const units = ref([])

// 沒有新增權限的人不顯示［新增］按鈕
const config = {
  ...companyItemsList,
  primaryAction: authStore.hasPermission('COMPANY_ITEM_CREATE')
    ? companyItemsList.primaryAction
    : null,
  rowMenu: (row) => companyItemMenuItems(row, authStore),
}

// 後端清單只給單位代碼，一起取單位清單換成中文（新增表單也會用到）
async function loadCompanyItems(params) {
  const [page, unitList] = await Promise.all([fetchCompanyItems(params), fetchUnits()])
  units.value = unitList
  return { ...page, content: page.content.map((item) => toCompanyItemRow(item, unitList)) }
}

// 需要原因的操作：停用、重新啟用（安全庫存只在詳情頁）
const openDialog = ref('') // deactivate、activate
const target = shallowRef(null) // 選單點的那一列
const safetyStockQty = ref(0)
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
      () => submitCompanyItem(row.id, { version: row.version }),
      `${row.itemCode} 已送審，等待採購主管核准`,
    )
    if (commandError.value) notify.error(commandError.value.message)
    return
  }
  target.value = row
  commandError.value = null
  openDialog.value = key
}

function handleConfirm(name, reason) {
  const i = target.value
  if (name === 'deactivate') {
    run(() => deactivateCompanyItem(i.id, { reason, version: i.version }), '商品已停用')
  } else if (name === 'activate') {
    run(() => activateCompanyItem(i.id, { reason, version: i.version }), '商品已重新啟用')
  }
}

// 新增成功後直接進入詳情頁
function handleSaved(saved, { submitted, conversionFailure, submitFailure }) {
  if (conversionFailure) {
    notify.error('商品已建立，但單位換算沒有存成功，請再設定一次')
  } else if (submitFailure) {
    notify.error(`${saved.itemCode} 已存成草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.itemCode} 已建立並送審`)
  } else {
    notify.success(`${saved.itemCode} 已存成草稿`)
  }
  router.push({ name: 'companyItemDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadCompanyItems"
    :count="fetchCompanyItems"
    @primary="formDialog.openCreate()"
    @menu-select="handleMenu"
  />
  <CompanyItemFormDialog ref="formDialog" :units="units ?? []" @saved="handleSaved" />
  <CompanyItemReasonDialogs
    v-model:open-dialog="openDialog"
    :units="units ?? []"
    v-model:safety-stock-qty="safetyStockQty"
    :item="target"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="handleConfirm"
  />
</template>
