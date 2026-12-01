// 客戶：串接後端的 /api/v1/customers（CustomerController）。
// 欄位依後端 DTO：CustomerResponse、CreateCustomerRequest、UpdateCustomerRequest…
import http from './http'

// GET /customers?keyword=&status=&page=&size=：客戶清單（分頁，一頁最多 100 筆）
export async function fetchCustomers(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/customers', { params })
  return data
}

// GET /customers/{id}：客戶詳情
export async function fetchCustomer(id) {
  const { data } = await http.get(`/customers/${id}`)
  return data
}

/**
 * 建立客戶草稿：POST /customers（編號由系統產生；付款條件預設 DUE_0，不在建立時指定）
 * @param {{ name, taxId, contactName, phone, email, address }} body
 */
export async function createCustomer(body) {
  const { data } = await http.post('/customers', body)
  return data
}

/**
 * 修改客戶：PATCH /customers/{id}（須送出全部可編輯欄位；空的欄位送 null）
 * 草稿、退回可改全部欄位；啟用中只能改聯絡資料，名稱與統編鎖定
 */
export async function updateCustomer(id, body) {
  const { data } = await http.patch(`/customers/${id}`, body)
  return data
}

// 送審／重新送審：POST /customers/{id}/submit
export async function submitCustomer(id, { version }) {
  const { data } = await http.post(`/customers/${id}/submit`, { version })
  return data
}

// 停用／重新啟用：POST /customers/{id}/deactivate、/activate（必填原因，不另走核准）
export async function deactivateCustomer(id, { reason, version }) {
  const { data } = await http.post(`/customers/${id}/deactivate`, { reason, version })
  return data
}

export async function activateCustomer(id, { reason, version }) {
  const { data } = await http.post(`/customers/${id}/activate`, { reason, version })
  return data
}

// 修改付款條件：PUT /customers/{id}/payment-term（必填原因）
export async function changePaymentTerm(id, { paymentTerm, reason, version }) {
  const { data } = await http.put(`/customers/${id}/payment-term`, { paymentTerm, reason, version })
  return data
}
