<script setup>
import { fetchDeliveryOrders } from '@/api/deliveryOrders'
import ListPage from '@/components/ListPage.vue'
import { deliveryOrdersList, toDeliveryOrderRow } from '@/config/deliveryOrders'

// 出貨單清單（WH-03）：GET /api/v1/delivery-orders。
// 分頁、搜尋（後端只比對 DO 編號）、狀態篩選與排序都交給後端。
// 沒有新增按鈕：出貨單只能從已核准的銷售單「通知出貨」產生。點 DO 編號進入詳情。
async function loadDeliveryOrders({ page, size, keyword, status, sort }) {
  const result = await fetchDeliveryOrders({ page, size, keyword, status, sort })
  return { ...result, content: result.content.map(toDeliveryOrderRow) }
}
</script>

<template>
  <ListPage :config="deliveryOrdersList" :load="loadDeliveryOrders" />
</template>
