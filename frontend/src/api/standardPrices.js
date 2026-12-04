// 標準售價：串接後端的 /api/v1/standard-prices（StandardPriceController）。
// 欄位依後端 DTO：StandardPriceResponse、CreateStandardPriceRequest、RevokePriceRequest
import http from './http'

// GET /standard-prices/{id}：單一價格版本
export async function fetchStandardPrice(id) {
  const { data } = await http.get(`/standard-prices/${id}`)
  return data
}

// GET /standard-prices?companyItemId=&status=&effectiveState=&page=&size=：價格版本清單（預設依生效日，新的在前）
// effectiveState：UPCOMING 待生效、EFFECTIVE 生效中、EXPIRED 已截止，由後端依今天判斷
export async function fetchStandardPrices(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/standard-prices', { params })
  return data
}

/**
 * 新增標準售價：POST /standard-prices（沒有草稿，建立後直接送業務主管覆核）
 * 商品須為啟用中；計價單位須為庫存基準單位或已設定換算的單位；同料號同單位同時只能有一筆待覆核
 * 生效日不填代表核准當天生效，截止日不填代表不限期
 * @param {{ companyItemId: number, pricingUnit: string, unitPriceExcludingTax: number, effectiveFrom?: string, effectiveTo?: string }} body
 */
export async function createStandardPrice(body) {
  const { data } = await http.post('/standard-prices', body)
  return data
}

// 撤銷生效中的價格：POST /standard-prices/{id}/revoke（原因必填）
export async function revokeStandardPrice(id, { reason, version }) {
  const { data } = await http.post(`/standard-prices/${id}/revoke`, { reason, version })
  return data
}
