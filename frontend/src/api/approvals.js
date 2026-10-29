// 共用核准：串接後端的 /api/v1/approval-requests（ApprovalController）。
// 欄位依後端 DTO：ApprovalSummaryResponse、ApprovalDetailResponse、ApproveRequest、ReturnRequest
import http from './http'

// GET /approval-requests/my-pending：我可以核准的申請（後端已排除自己建立或送審的）
export async function fetchMyPendingApprovals(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/approval-requests/my-pending', { params })
  return data
}

// GET /approval-requests/{id}：申請內容、警示與歷次動作
export async function fetchApproval(id) {
  const { data } = await http.get(`/approval-requests/${id}`)
  return data
}

// 核准：POST /approval-requests/{id}/approve（意見選填；不帶目標版本）
export async function approveRequest(id, { comment }) {
  const { data } = await http.post(`/approval-requests/${id}/approve`, { comment })
  return data
}

// 退回：POST /approval-requests/{id}/return（意見必填）
export async function returnRequest(id, { comment }) {
  const { data } = await http.post(`/approval-requests/${id}/return`, { comment })
  return data
}
