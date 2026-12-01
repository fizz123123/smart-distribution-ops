// 公司料號（商品）：串接後端的 /api/v1/company-items（CompanyItemController、InventoryPolicyController）。
// 欄位依後端 DTO：CompanyItemSummaryResponse、CompanyItemDetailResponse、CreateCompanyItemRequest…
import http from './http'

// GET /company-items?keyword=&status=&page=&size=：商品清單（分頁，一頁最多 100 筆）
export async function fetchCompanyItems(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/company-items', { params })
  return data
}

// GET /company-items/{id}：商品詳情（含單位換算、安全庫存）
export async function fetchCompanyItem(id) {
  const { data } = await http.get(`/company-items/${id}`)
  return data
}

/**
 * 建立商品草稿：POST /company-items（公司料號存檔前去除空白並轉大寫）
 * @param {{ itemCode, name, baseUnit, preferredSupplierId }} body
 */
export async function createCompanyItem(body) {
  const { data } = await http.post('/company-items', body)
  return data
}

/**
 * 修改商品：PATCH /company-items/{id}（須送出全部可編輯欄位；偏好供應商送 null 代表清空）
 * 草稿、退回可改料號、品名、基準單位；已設定單位換算時不能改基準單位
 */
export async function updateCompanyItem(id, body) {
  const { data } = await http.patch(`/company-items/${id}`, body)
  return data
}

/**
 * 整份取代單位換算：PUT /company-items/{id}/unit-conversions（不含基準單位；空清單＝清除全部）
 * @param {{ unitConversions: { unit, factor }[], version }} body
 */
export async function replaceUnitConversions(id, body) {
  const { data } = await http.put(`/company-items/${id}/unit-conversions`, body)
  return data
}

// 送審／重新送審：POST /company-items/{id}/submit
export async function submitCompanyItem(id, { version }) {
  const { data } = await http.post(`/company-items/${id}/submit`, { version })
  return data
}

// 停用／重新啟用：POST /company-items/{id}/deactivate、/activate（必填原因，不另走核准）
export async function deactivateCompanyItem(id, { reason, version }) {
  const { data } = await http.post(`/company-items/${id}/deactivate`, { reason, version })
  return data
}

export async function activateCompanyItem(id, { reason, version }) {
  const { data } = await http.post(`/company-items/${id}/activate`, { reason, version })
  return data
}

/**
 * 修改安全庫存：PUT /company-items/{id}/inventory-policy（採購主管；必填原因）
 * version 是安全庫存自己的版本，和商品的版本分開
 */
export async function updateInventoryPolicy(id, { safetyStockBaseQty, reason, version }) {
  const { data } = await http.put(`/company-items/${id}/inventory-policy`, {
    safetyStockBaseQty,
    reason,
    version,
  })
  return data
}
