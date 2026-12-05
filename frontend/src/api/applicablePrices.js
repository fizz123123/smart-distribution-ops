// 訂單取價：串接後端的 /api/v1/prices/applicable（ApplicablePriceController）。
// 欄位依後端 DTO：ApplicablePriceResponse。
import http from './http'

/**
 * GET /prices/applicable?customerItemMappingId=&unit=&date=：某個客戶料號、訂購單位在訂單日期適用的價格（要有 SO_CREATE）。
 * 後端先找客戶價格，沒有才用標準售價；date 不帶就是今天，不能是未來。
 * 回傳 { current, next }：
 * - current：那一天適用的價格 { source, priceId, unitPriceExcludingTax, effectiveFrom, effectiveTo, unitPriceEditable }；
 *   沒有價格時是 null。source 是 CUSTOMER_PRICE 或 STANDARD_PRICE。
 *   unitPriceEditable 由後端決定單價能不能改：標準售價可以（只能往上調），客戶價格不行。
 * - next：之後第一次價格變動 { appliesFrom, price }，沒有排定的變動時是 null。
 */
export async function fetchApplicablePrice({ customerItemMappingId, unit, date }) {
  const { data } = await http.get('/prices/applicable', {
    params: { customerItemMappingId, unit, date },
  })
  return data
}
