<script setup>
import { ref } from 'vue'

import { fetchOpenPurchaseOrders } from '@/api/goodsReceipts'
import { fetchUnits } from '@/api/units'
import ListPage from '@/components/ListPage.vue'
import GoodsReceiptFormDialog from '@/components/goodsReceipts/GoodsReceiptFormDialog.vue'
import OpenPurchaseOrderDialog from '@/components/goodsReceipts/OpenPurchaseOrderDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { openPurchaseOrdersList, toOpenPurchaseOrderRow } from '@/config/goodsReceipts'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 待收貨（WH-01）：GET /goods-receipts/open-purchase-orders，只做收貨；已過帳的紀錄在「收貨單」頁。
// 後端沒有搜尋與篩選，可以依預計到貨日或 PO 編號排序。
// 點 PO 編號看待收明細；倉管按操作欄的［驗收入庫］圖示一次收一張採購單，過帳後重新載入。
const authStore = useAuthStore()

const listPage = ref(null)
const detailDialog = ref(null)
const formDialog = ref(null)

const { data: units } = useAsync(fetchUnits)

const config = {
  ...openPurchaseOrdersList,
  directActions: true,
  rowMenu: authStore.hasPermission('GOODS_RECEIPT_POST')
    ? () => [{ key: 'receive', label: '驗收入庫', icon: 'inspect' }]
    : null,
}

async function loadOpenPurchaseOrders({ page, size, sort }) {
  // 單位清單查不到時不擋清單，單位先顯示代碼
  const [result, unitList] = await Promise.all([
    fetchOpenPurchaseOrders({ page, size, sort }),
    units.value ?? fetchUnits().catch(() => []),
  ])
  return { ...result, content: result.content.map((po) => toOpenPurchaseOrderRow(po, unitList)) }
}

function handlePosted(receipt, po) {
  notify.success(`${po.poNumber} 已過帳收貨（${receipt.receiptNumber}）`)
  listPage.value?.reload()
}
</script>

<template>
  <ListPage
    ref="listPage"
    :config="config"
    :load="loadOpenPurchaseOrders"
    @open-row="detailDialog.open($event)"
    @menu-select="(key, row) => formDialog.open(row)"
  />
  <OpenPurchaseOrderDialog
    ref="detailDialog"
    :units="units ?? []"
    @receive="formDialog.open($event)"
  />
  <GoodsReceiptFormDialog ref="formDialog" :units="units ?? []" @posted="handlePosted" />
</template>
