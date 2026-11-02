<script setup>
import { ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import {
  activateSupplier,
  deactivateSupplier,
  fetchSuppliers,
  submitSupplier,
} from '@/api/suppliers'
import ListPage from '@/components/ListPage.vue'
import SupplierFormDialog from '@/components/suppliers/SupplierFormDialog.vue'
import SupplierReasonDialogs from '@/components/suppliers/SupplierReasonDialogs.vue'
import { supplierMenuItems, suppliersList, toSupplierRow } from '@/config/suppliers'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 供應商管理（MDM-04）：GET /api/v1/suppliers。
// 一次取回（最多 100 筆），篩選與搜尋（編號、名稱、統編）由前端處理。
// 點供應商編號進入詳情；「⋯」選單的規則和詳情頁共用 supplierActions。
const router = useRouter()
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)

// 沒有新增權限的人不顯示［新增］按鈕
const config = {
  ...suppliersList,
  primaryAction: authStore.hasPermission('SUPPLIER_CREATE') ? suppliersList.primaryAction : null,
  rowMenu: (row) => supplierMenuItems(row, authStore),
}

async function loadSuppliers() {
  const page = await fetchSuppliers({ page: 0, size: 100 })
  return { ...page, content: page.content.map(toSupplierRow) }
}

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
      () => submitSupplier(row.id, { version: row.version }),
      `${row.supplierCode} 已送審，等待採購主管核准`,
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
    run(() => deactivateSupplier(c.id, { reason, version: c.version }), '供應商已停用')
  } else if (name === 'activate') {
    run(() => activateSupplier(c.id, { reason, version: c.version }), '供應商已重新啟用')
  }
}

// 新增成功後直接進入詳情頁；編輯成功留在清單並重新載入
function handleSaved(saved, { created, submitted, submitFailure }) {
  if (!created) {
    notify.success('供應商資料已更新')
    listPage.value?.reload()
    return
  }
  if (submitFailure) {
    notify.error(`${saved.supplierCode} 已存成草稿，但送審失敗：${submitFailure.message}`)
  } else if (submitted) {
    notify.success(`${saved.supplierCode} 已建立並送審`)
  } else {
    notify.success(`${saved.supplierCode} 已存成草稿`)
  }
  router.push({ name: 'supplierDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadSuppliers"
    @primary="formDialog.openCreate()"
    @menu-select="handleMenu"
  />
  <SupplierFormDialog ref="formDialog" @saved="handleSaved" />
  <SupplierReasonDialogs
    v-model:open-dialog="openDialog"
    :supplier="target"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="handleConfirm"
  />
</template>
