<script setup>
import { fetchMyPendingApprovals } from '@/api/approvals'
import ListPage from '@/components/ListPage.vue'
import { approvalsList as config, toApprovalRow } from '@/config/approvals'

// 核准作業（APR-01）：GET /api/v1/approval-requests/my-pending。
// 後端只回傳目前使用者有權核准、而且不是自己建立或送審的申請。點目標進入資料頁（或申請詳情）處理。
// 分頁交給後端（一頁 20 筆）。
async function loadApprovals({ page, size, sort }) {
  const result = await fetchMyPendingApprovals({ page, size, sort })
  return { ...result, content: result.content.map(toApprovalRow) }
}
</script>

<template>
  <ListPage :config="config" :load="loadApprovals" />
</template>
