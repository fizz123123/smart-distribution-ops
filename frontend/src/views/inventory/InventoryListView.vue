<script setup>
import { ref, shallowRef } from 'vue'

import { fetchInventoryBalances } from '@/api/inventory'
import { fetchUnits } from '@/api/units'
import ListPage from '@/components/ListPage.vue'
import InventoryAdjustmentFormDialog from '@/components/inventory/InventoryAdjustmentFormDialog.vue'
import { inventoryList, toBalanceRow } from '@/config/inventory'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 庫存清單（WH-02）：GET /api/v1/inventory/balances。
// 一次取回（最多 100 筆），分頁篩選與搜尋（公司料號、品名）由前端處理。
// 倉管主管可以批次調整多項商品；單一商品的調整在商品庫存頁。
const authStore = useAuthStore()
const listPage = ref(null)
const formDialog = ref(null)
const units = shallowRef([])

const config = {
  ...inventoryList,
  primaryAction: authStore.hasPermission('INVENTORY_ADJUSTMENT_POST') ? '批次調整' : null,
}

async function loadBalances() {
  const [page, unitList] = await Promise.all([
    fetchInventoryBalances({ page: 0, size: 100 }),
    fetchUnits(),
  ])
  units.value = unitList
  return { ...page, content: page.content.map((b) => toBalanceRow(b, unitList)) }
}

function handleSaved(saved) {
  notify.success(`${saved.adjustmentNumber} 已過帳`)
  listPage.value?.reload()
}
</script>

<template>
  <ListPage ref="listPage" :config="config" :load="loadBalances" @primary="formDialog.open()" />
  <InventoryAdjustmentFormDialog ref="formDialog" :units="units" @saved="handleSaved" />
</template>
