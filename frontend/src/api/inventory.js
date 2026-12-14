// 庫存：串接後端的 /api/v1/inventory（InventoryController、InventoryAdjustmentController）。
// 欄位依後端 DTO：InventoryBalanceResponse、InventoryTransactionResponse、InventoryReservationResponse、
// InventoryAdjustmentResponse
import http from './http'

// GET /inventory/balances?keyword=&page=&size=：庫存清單（分頁，依公司料號排序，一頁最多 100 筆）
export async function fetchInventoryBalances(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/inventory/balances', { params })
  return data
}

// GET /inventory/items/{id}/transactions：商品庫存異動歷程（分頁，最新的在前）
export async function fetchItemTransactions(companyItemId, params = { page: 0, size: 100 }) {
  const { data } = await http.get(`/inventory/items/${companyItemId}/transactions`, { params })
  return data
}

// GET /inventory/items/{id}/reservations：預留明細（每筆預留含事件；不分頁）
export async function fetchItemReservations(companyItemId) {
  const { data } = await http.get(`/inventory/items/${companyItemId}/reservations`)
  return data
}

// GET /inventory/adjustments/{id}：調整詳情
export async function fetchInventoryAdjustment(id) {
  const { data } = await http.get(`/inventory/adjustments/${id}`)
  return data
}

/**
 * 過帳調整：POST /inventory/adjustments（期初庫存也用這支，reasonType＝OPENING_BALANCE）
 * 數量是庫存基準單位，增加為正、減少為負
 * @param {{ reasonType: string, description: string,
 *   lines: { companyItemId: number, quantityChangeBase: number }[] }} body
 */
export async function postInventoryAdjustment(body) {
  const { data } = await http.post('/inventory/adjustments', body)
  return data
}

/**
 * 反向更正：POST /inventory/adjustments/{id}/reverse
 * 只沖銷 lineIds 指定的原明細，新增一張數量相反的調整；回傳的是新的那張。
 * 原調整全部明細都沖銷過是 REVERSED，只沖銷部分是 PARTIALLY_REVERSED
 * @param {{ lineIds: number[], reason: string, version: number }} body
 */
export async function reverseInventoryAdjustment(id, body) {
  const { data } = await http.post(`/inventory/adjustments/${id}/reverse`, body)
  return data
}
