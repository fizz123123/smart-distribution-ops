import { fetchCustomerPrices } from '@/api/customerPrices'
import { usePagedQuery } from '@/composables/usePagedQuery'

/**
 * 某個客戶料號的價格，一次查一頁（GET /customer-prices）。
 * filters 是固定的查詢條件，例如 { effectiveState: 'EFFECTIVE' } 或 { status: 'PENDING_REVIEW' }。
 * 回傳的東西見 usePagedQuery；options.immediate 為 false 時不自動查（例如沒有查看權限）。
 */
export function useCustomerPricePage(mappingId, filters = {}, options = {}) {
  return usePagedQuery(
    (page) => fetchCustomerPrices({ customerItemMappingId: mappingId.value, ...filters, page }),
    options,
  )
}
