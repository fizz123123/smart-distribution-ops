// 供應商：串接後端的 /api/v1/suppliers（SupplierController）。
// 欄位依後端 DTO：SupplierResponse、CreateSupplierRequest、UpdateSupplierRequest…
import http from './http'

// GET /suppliers?keyword=&status=&page=&size=：供應商管理（分頁，一頁最多 100 筆）
export async function fetchSuppliers(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/suppliers', { params })
  return data
}

// GET /suppliers/{id}：供應商詳情
export async function fetchSupplier(id) {
  const { data } = await http.get(`/suppliers/${id}`)
  return data
}

/**
 * 建立供應商草稿：POST /suppliers（編號由系統產生）
 * @param {{ name, taxId, contactName, phone, email, address }} body
 */
export async function createSupplier(body) {
  const { data } = await http.post('/suppliers', body)
  return data
}

/**
 * 修改供應商：PATCH /suppliers/{id}（須送出全部可編輯欄位；空的欄位送 null）
 * 草稿、退回可改全部欄位；啟用中只能改聯絡資料，名稱與統編鎖定
 */
export async function updateSupplier(id, body) {
  const { data } = await http.patch(`/suppliers/${id}`, body)
  return data
}

// 送審／重新送審：POST /suppliers/{id}/submit
export async function submitSupplier(id, { version }) {
  const { data } = await http.post(`/suppliers/${id}/submit`, { version })
  return data
}

// 停用／重新啟用：POST /suppliers/{id}/deactivate、/activate（必填原因，不另走核准）
export async function deactivateSupplier(id, { reason, version }) {
  const { data } = await http.post(`/suppliers/${id}/deactivate`, { reason, version })
  return data
}

export async function activateSupplier(id, { reason, version }) {
  const { data } = await http.post(`/suppliers/${id}/activate`, { reason, version })
  return data
}
