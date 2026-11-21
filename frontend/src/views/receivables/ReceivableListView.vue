<script setup>
import { fetchReceivables } from '@/api/receivables'
import ListPage from '@/components/ListPage.vue'
import { receivablesList, toReceivableRow } from '@/config/receivables'

// 應收帳款清單（FIN-01）：GET /api/v1/receivables。
// 分頁、搜尋、狀態與到期篩選、排序都交給後端；到期日的紅、橘色依後端回的 dueStatus。
// 沒有新增按鈕：應收由出貨過帳產生。點應收編號進入詳情確認應收或更正發票。
async function loadReceivables(params) {
  const result = await fetchReceivables(params)
  return { ...result, content: result.content.map(toReceivableRow) }
}
</script>

<template>
  <ListPage :config="receivablesList" :load="loadReceivables" />
</template>
