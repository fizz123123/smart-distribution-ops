// 收款單：串接後端的 /api/v1/payments（PaymentController）。
// 欄位依後端 DTO：PaymentSummaryResponse、PaymentDetailResponse。
// 收款建立即確認，沒有草稿也不能修改；錯了只能由財務主管作廢，作廢後應收的未收餘額恢復。
import http from './http'

// GET /payments?keyword=&status=&customerId=&page=&size=&sort=：收款清單（keyword 比對收款編號、參考號碼）
export async function fetchPayments(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/payments', { params })
  return data
}

// GET /payments/{id}：收款詳情（含核銷明細；作廢後明細仍列出，但不算進應收的已收金額）
export async function fetchPayment(id) {
  const { data } = await http.get(`/payments/${id}`)
  return data
}

/**
 * 登錄收款並核銷：POST /payments（只限同一個客戶、已確認且還有餘額的應收）
 * 每筆分配不超過未收餘額，分配加總要等於收款金額；金額都是整數元
 * clientRequestId 每次收款操作產生一個，同一個值重送時後端回傳原本那筆，不會重複收款
 * @param {{ clientRequestId, customerId, receivedDate, amount, method, referenceNumber,
 *   allocations: { receivableId, allocatedAmount }[] }} body
 */
export async function confirmPayment(body) {
  const { data } = await http.post('/payments', body)
  return data
}

// 作廢：POST /payments/{id}/void（只限已確認；核銷的應收恢復未收餘額，不能復原）
export async function voidPayment(id, { reason, version }) {
  const { data } = await http.post(`/payments/${id}/void`, { reason, version })
  return data
}
