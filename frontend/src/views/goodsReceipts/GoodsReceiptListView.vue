<script setup>
import { fetchGoodsReceipts } from '@/api/goodsReceipts'
import ListPage from '@/components/ListPage.vue'
import { goodsReceiptsList, toGoodsReceiptRow } from '@/config/goodsReceipts'

// 收貨單清單（WH-01）：GET /goods-receipts，已過帳的收貨紀錄，新的在前。
// 後端只能翻頁與排序，可以依收貨編號或到貨日排序；點收貨編號進入收貨單詳情。
async function loadGoodsReceipts({ page, size, sort }) {
  const result = await fetchGoodsReceipts({ page, size, sort })
  return { ...result, content: result.content.map(toGoodsReceiptRow) }
}
</script>

<template>
  <ListPage :config="goodsReceiptsList" :load="loadGoodsReceipts" />
</template>
