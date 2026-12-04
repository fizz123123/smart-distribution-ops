// 銷售訂單：串接後端的 /api/v1/sales-orders（SalesOrderController）。
// 欄位依後端 DTO：SalesOrderSummaryResponse、SalesOrderDetailResponse、CreateSalesOrderRequest…
// 核准與退回不在這裡，走核准作業（/approval-requests）。
import http from './http'

// GET /sales-orders?keyword=&status=&customerId=&page=&size=：訂單清單（keyword 比對 SO 編號與客戶訂單編號）
export async function fetchSalesOrders(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/sales-orders', { params })
  return data
}

// GET /sales-orders/responsible-sales-options：可以當負責業務的人（啟用中的業務，依姓名排序，不分頁）
// 有 SO_CREATE 或 SO_VIEW 就能查；回傳 [{ id, name }]
export async function fetchResponsibleSalesOptions() {
  const { data } = await http.get('/sales-orders/responsible-sales-options')
  return data
}

// GET /sales-orders/{id}：訂單詳情。草稿與退回的價格、金額是依目前主檔試算，送審後是快照
export async function fetchSalesOrder(id) {
  const { data } = await http.get(`/sales-orders/${id}`)
  return data
}

/**
 * 建立草稿：POST /sales-orders（草稿只要求客戶，交貨資料與明細送審時才檢查）
 * @param {{ customerId, customerOrderNumber, responsibleSalesUserId, requestedDeliveryDate,
 *   deliveryMethod, deliveryAddress, contactName, contactPhone, remark, lines }} body
 */
export async function createSalesOrder(body) {
  const { data } = await http.post('/sales-orders', body)
  return data
}

// 修改草稿：PUT /sales-orders/{id}（只限草稿與退回；整份取代，明細全部重新送出）
export async function updateSalesOrder(id, body) {
  const { data } = await http.put(`/sales-orders/${id}`, body)
  return data
}

// 送審：POST /sales-orders/{id}/submit（後端重新取得生效價格、換算與付款條件並保存快照）
export async function submitSalesOrder(id, { version }) {
  const { data } = await http.post(`/sales-orders/${id}/submit`, { version })
  return data
}

// 放棄草稿：POST /sales-orders/{id}/cancel（只限草稿與退回）
export async function cancelSalesOrder(id, { version }) {
  const { data } = await http.post(`/sales-orders/${id}/cancel`, { version })
  return data
}
