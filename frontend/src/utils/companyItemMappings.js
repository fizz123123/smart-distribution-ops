// 商品詳情的「客戶料號對應」：後端沒有依商品篩選的參數，只能用關鍵字（公司料號）查，
// 再依商品 id 過濾。把查到的分頁全部讀完，才不會漏掉第 101 筆以後的對應。
export async function loadCompanyItemMappings(fetchPage, itemId, itemCode) {
  const matches = new Map()
  let page = 0
  let totalPages = 1
  do {
    const result = await fetchPage({ keyword: itemCode, page, size: 100 })
    for (const mapping of result.content ?? []) {
      if (mapping.companyItem.id === itemId) matches.set(mapping.id, mapping)
    }
    totalPages = result.totalPages
    page += 1
  } while (page < totalPages)
  return [...matches.values()]
}
