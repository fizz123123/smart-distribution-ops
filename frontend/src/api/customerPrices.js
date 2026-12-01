// 客戶價格：串接後端的 /api/v1/customer-prices（CustomerPriceController）。
// 欄位依後端 DTO：CustomerPriceResponse、CreateCustomerPriceRequest、RevokeCustomerPriceRequest
import http from './http'

// GET /customer-prices?customerItemMappingId=&status=&effectiveState=&page=&size=：價格清單（新的在前）
// effectiveState：UPCOMING 待生效、EFFECTIVE 生效中、EXPIRED 已截止，由後端依今天判斷
export async function fetchCustomerPrices(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/customer-prices', { params })
  return data
}

// GET /customer-prices/{id}：價格詳情
export async function fetchCustomerPrice(id) {
  const { data } = await http.get(`/customer-prices/${id}`)
  return data
}

/**
 * 新增價格：POST /customer-prices（沒有草稿，建立後直接送業務主管覆核）
 * 計價單位須為庫存基準單位或已設定換算的單位；同料號同單位同時只能有一筆待覆核
 * 生效日不填代表核准當天生效，截止日不填代表不限期
 * @param {{ customerItemMappingId: number, pricingUnit: string, unitPriceExcludingTax: number, effectiveFrom?: string, effectiveTo?: string }} body
 */
export async function createCustomerPrice(body) {
  const { data } = await http.post('/customer-prices', body)
  return data
}

// 撤銷生效中的價格：POST /customer-prices/{id}/revoke（原因必填）
export async function revokeCustomerPrice(id, { reason, version }) {
  const { data } = await http.post(`/customer-prices/${id}/revoke`, { reason, version })
  return data
}
