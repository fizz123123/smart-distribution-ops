import { fetchStandardPrices } from '@/api/standardPrices'
import { usePagedQuery } from '@/composables/usePagedQuery'

/**
 * 某項商品的標準售價，一次查一頁（GET /standard-prices）。
 * filters 是固定的查詢條件，例如 { effectiveState: 'EFFECTIVE' } 或 { status: 'PENDING_REVIEW' }。
 * 沒有查看權限時傳 { immediate: false }，就不會去查。回傳的東西見 usePagedQuery。
 */
export function useStandardPricePage(itemId, filters = {}, options = {}) {
  return usePagedQuery(
    (page) => fetchStandardPrices({ companyItemId: itemId.value, ...filters, page }),
    options,
  )
}
