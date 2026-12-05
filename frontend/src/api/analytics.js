// 營運分析：串接後端的 /api/v1/analytics（OverviewAnalyticsController、SalesAnalyticsController 等）。
// 欄位依後端 DTO：OverviewAnalysisResponse、SalesAnalysisResponse、ShortageAnalysisResponse、
// CustomerCoolingResponse、ReceivableAnalysisResponse、MetricComparison、AnalyticsPeriodResponse。
// 所有數字都由後端計算，前端只負責畫圖與顯示。
import http from './http'

// 五支分析 API。resource 是前端用的名字，對到後端的路徑：
// - overview：營運總覽（只有 DASHBOARD_VIEW_ALL），整合另外四支的重點數字
// - sales：接單與營收（比較、近六個月趨勢、客戶與商品貢獻、未出貨）
// - shortage：缺貨與採購（料號風險、供應商表現）；只看目前狀態，不收期間
// - cooling：交易降溫客戶；期間只影響近期交易的證據
// - receivable：應收與逾期（摘要、帳齡、到期清單）；只看目前狀態，不收期間
const ANALYSIS_PATHS = {
  overview: 'overview',
  sales: 'sales',
  shortage: 'shortages',
  cooling: 'customer-cooling',
  receivable: 'receivables',
}

/**
 * GET /analytics/{分析}?from=&to=
 * from、to 要一起帶或一起不帶；都不帶時是本月 1 日到今天，對上月同期。
 * 起日晚於迄日或超過 366 天回 ANALYTICS_PERIOD_INVALID。
 * @param {AbortSignal} [signal] 換期間或離開頁面時用來取消還沒回來的請求
 */
export async function fetchAnalytics(resource, params = {}, signal) {
  const { data } = await http.get(`/analytics/${ANALYSIS_PATHS[resource]}`, { params, signal })
  return data
}

// 接單與營收的來源明細（後端分頁）：某個數字是由哪些單據加起來的
const SOURCE_PATHS = {
  revenue: 'revenue-sources',
  newOrder: 'new-order-sources',
  cancellation: 'cancellation-sources',
  backlog: 'backlog-sources',
}

/**
 * GET /analytics/sales/{來源}?from=&to=&customerId=&companyItemId=&page=&size=
 * 排序由後端固定（期間型依日期新到舊、未出貨依交期早到晚），帶 sort 會回 400，所以不送。
 * 未出貨來源另外收 supplyStatus、overdueOnly，不收期間。
 */
export async function fetchAnalyticsSources(kind, params, signal) {
  const { data } = await http.get(`/analytics/sales/${SOURCE_PATHS[kind]}`, { params, signal })
  return data
}
