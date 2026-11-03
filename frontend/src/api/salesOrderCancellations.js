// 未出貨餘量取消：串接後端的 SalesOrderCancellationController。
// 欄位依後端 DTO：SalesOrderCancellationResponse、CreateSalesOrderCancellationRequest…
import http from './http'

// GET /sales-orders/{id}/cancellations：這張訂單的取消申請
export async function fetchSalesOrderCancellations(salesOrderId) {
  const { data } = await http.get(`/sales-orders/${salesOrderId}/cancellations`)
  return data
}

// GET /sales-order-cancellations/{id}：取消申請詳情
export async function fetchSalesOrderCancellation(id) {
  const { data } = await http.get(`/sales-order-cancellations/${id}`)
  return data
}

/**
 * 建立取消申請：POST /sales-orders/{id}/cancellations（同一張訂單同時只能有一張未完成的申請）
 * 數量用該明細的訂購單位
 * @param {{ reason: string, lines: { salesOrderLineId: number, quantity: number }[] }} body
 */
export async function createSalesOrderCancellation(salesOrderId, body) {
  const { data } = await http.post(`/sales-orders/${salesOrderId}/cancellations`, body)
  return data
}

// 修改取消申請：PATCH /sales-order-cancellations/{id}（只限草稿與退回）
export async function updateSalesOrderCancellation(id, body) {
  const { data } = await http.patch(`/sales-order-cancellations/${id}`, body)
  return data
}

// 送審：POST /sales-order-cancellations/{id}/submit
export async function submitSalesOrderCancellation(id, { version }) {
  const { data } = await http.post(`/sales-order-cancellations/${id}/submit`, { version })
  return data
}

// 撤回不想送出的申請：POST /sales-order-cancellations/{id}/withdraw（只限草稿與退回）
export async function withdrawSalesOrderCancellation(id, { version }) {
  const { data } = await http.post(`/sales-order-cancellations/${id}/withdraw`, { version })
  return data
}
