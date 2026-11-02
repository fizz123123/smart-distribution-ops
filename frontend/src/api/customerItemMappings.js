// 客戶料號對應：串接後端的 /api/v1/customer-item-mappings（CustomerItemMappingController）。
// 欄位依後端 DTO：CustomerItemMappingResponse、CreateCustomerItemMappingRequest…
import http from './http'

// GET /customer-item-mappings?customerId=&keyword=&status=&page=&size=：客戶料號對應清單
export async function fetchCustomerItemMappings(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/customer-item-mappings', { params })
  return data
}

// GET /customer-item-mappings/{id}：客戶料號對應詳情
export async function fetchCustomerItemMapping(id) {
  const { data } = await http.get(`/customer-item-mappings/${id}`)
  return data
}

/**
 * 建立客戶料號草稿：POST /customer-item-mappings
 * 客戶與公司料號都須為已啟用；客戶料號選填，未填時以公司料號代入
 * @param {{ customerId: number, customerItemCode: string|null, companyItemId: number }} body
 */
export async function createCustomerItemMapping(body) {
  const { data } = await http.post('/customer-item-mappings', body)
  return data
}

// 修改客戶料號：PATCH /customer-item-mappings/{id}（只有草稿與退回可以改；啟用後三個欄位都鎖定）
export async function updateCustomerItemMapping(id, body) {
  const { data } = await http.patch(`/customer-item-mappings/${id}`, body)
  return data
}

// 送審／重新送審：POST /customer-item-mappings/{id}/submit
export async function submitCustomerItemMapping(id, { version }) {
  const { data } = await http.post(`/customer-item-mappings/${id}/submit`, { version })
  return data
}

// 停用：POST /customer-item-mappings/{id}/deactivate（原因必填）
export async function deactivateCustomerItemMapping(id, { reason, version }) {
  const { data } = await http.post(`/customer-item-mappings/${id}/deactivate`, { reason, version })
  return data
}

// 重新啟用：POST /customer-item-mappings/{id}/activate（原因必填）
export async function activateCustomerItemMapping(id, { reason, version }) {
  const { data } = await http.post(`/customer-item-mappings/${id}/activate`, { reason, version })
  return data
}
