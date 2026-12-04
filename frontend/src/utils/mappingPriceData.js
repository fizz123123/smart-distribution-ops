// 客戶料號清單的價格：只查這一頁的客戶料號，每個料號各自向後端查「生效中」與「待覆核」的價格。
// 生效與否由後端的 effectiveState 判斷；每個查詢都把後端的分頁讀完，不會漏掉後面的單位。

// 把一個查詢的所有分頁讀完
async function allPricePages(fetchPage, params) {
  const prices = []
  let page = 0
  let totalPages = 1
  do {
    const result = await fetchPage({ ...params, page, size: 100 })
    prices.push(...result.content)
    totalPages = result.totalPages
    page += 1
  } while (page < totalPages)
  return prices
}

/**
 * @param mappings 這一頁的客戶料號
 * @param fetchPrices 查客戶價格的 API 函式
 * @param fetchStandardPrices 查標準售價的 API 函式；沒有查看權限時傳 null
 * @returns [{ mapping, prices, standardPrices }]，順序和 mappings 相同；standardPrices 是 null 代表沒查
 */
export async function loadMappingPriceData(mappings, fetchPrices, fetchStandardPrices = null) {
  const results = new Array(mappings.length)
  const standardByItem = new Map()
  let nextIndex = 0

  async function loadNext() {
    while (nextIndex < mappings.length) {
      const index = nextIndex++
      const mapping = mappings[index]
      const companyItemId = mapping.companyItem.id
      // 多個客戶料號對應同一個商品時，標準售價只查一次
      if (fetchStandardPrices && !standardByItem.has(companyItemId)) {
        standardByItem.set(
          companyItemId,
          allPricePages(fetchStandardPrices, { companyItemId, effectiveState: 'EFFECTIVE' }),
        )
      }
      const params = { customerItemMappingId: mapping.id }
      const [effective, pending, standardPrices] = await Promise.all([
        allPricePages(fetchPrices, { ...params, effectiveState: 'EFFECTIVE' }),
        allPricePages(fetchPrices, { ...params, status: 'PENDING_REVIEW' }),
        standardByItem.get(companyItemId) ?? null,
      ])
      results[index] = { mapping, prices: [...effective, ...pending], standardPrices }
    }
  }

  // 一次最多同時查 4 個客戶料號，避免一口氣送出太多請求
  await Promise.all(Array.from({ length: Math.min(4, mappings.length) }, loadNext))
  return results
}
