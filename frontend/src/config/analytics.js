// 營運分析（ANA-01）共用的文字與顯示格式。數字都由後端計算，這裡只轉成畫面上的文字。
import { formatMoney } from '@/utils/format'

// 後端 AnalyticsNote：指標算不出來時附上的原因，畫面改顯示這段文字，不顯示誤導的數字
export const ANALYTICS_NOTE_LABELS = {
  NO_PRIOR_BASELINE: '前期無比較基準',
  INSUFFICIENT_DATA: '資料不足',
  NO_RECENT_USAGE: '近 30 天無出貨',
  INSUFFICIENT_HISTORY: '採購紀錄不足',
}

// 變化率是小數（0.25 代表 25%），只轉成百分比文字，最多 1 位小數
export function formatChangeRate(rate) {
  if (rate === null || rate === undefined) {
    return ''
  }
  return Number(rate).toLocaleString('zh-TW', {
    style: 'percent',
    maximumFractionDigits: 1,
    signDisplay: 'exceptZero',
  })
}

// 變化額加上正負號：「+141,700.00」
export function formatSignedMoney(value, fractionDigits = 2) {
  if (value === null || value === undefined) {
    return formatMoney(value)
  }
  return `${Number(value) > 0 ? '+' : ''}${formatMoney(value, fractionDigits)}`
}

// 比較的方向，決定顏色與箭頭：up、down、flat
export function changeDirection(change) {
  const n = Number(change)
  if (n > 0) return 'up'
  if (n < 0) return 'down'
  return 'flat'
}

// ---- 本期的快速選項 ----
// 用語比照 ERP 的會計期間：本月累計、上月、本季累計、上季、本年累計。
// 只是幫使用者填好起迄日；比較的前期仍由後端依它的規則決定（06 號文件、D-083）。
// today：'YYYY-MM-DD'（台北時間）；回傳 Element Plus 日期選擇器 shortcuts 的格式
export function periodShortcuts(today) {
  const [y, m, d] = today.split('-').map(Number)
  // 月份是 0 或負數、日是 0 時，Date 會自己換到上一年或上個月的月底
  const date = (year, month, day) => new Date(year, month - 1, day)
  const end = date(y, m, d)
  const quarterStart = Math.floor((m - 1) / 3) * 3 + 1
  return [
    { text: '本月累計', value: () => [date(y, m, 1), end] },
    { text: '上月', value: () => [date(y, m - 1, 1), date(y, m, 0)] },
    { text: '本季累計', value: () => [date(y, quarterStart, 1), end] },
    { text: '上季', value: () => [date(y, quarterStart - 3, 1), date(y, quarterStart, 0)] },
    { text: '本年累計', value: () => [date(y, 1, 1), end] },
  ]
}

// 起迄日剛好是本月 1 日到今天＝後端的預設期間（本月累計）。
// 這時不帶起迄日查詢，前期才會是上個月同期；帶了日期，後端會改比緊接在前、天數相同的區間
export function isDefaultPeriod(range, today) {
  return Boolean(range) && range[0] === `${today.slice(0, 7)}-01` && range[1] === today
}

// ---- 分頁與權限 ----
// 和後端各個 Analytics*ServiceImpl 的 @PreAuthorize 一致：有其中一個權限就看得到那個分析（不看角色名稱）
export const SALES_PERMISSIONS = [
  'DASHBOARD_VIEW_ALL',
  'ANALYTICS_SALES_VIEW_ALL',
  'ANALYTICS_SALES_VIEW',
]
export const SHORTAGE_PERMISSIONS = ['DASHBOARD_VIEW_ALL', 'ANALYTICS_SHORTAGE_VIEW']
export const RECEIVABLE_PERMISSIONS = ['DASHBOARD_VIEW_ALL', 'ANALYTICS_RECEIVABLE_VIEW']
// 有任何一個分析權限，選單就顯示營運儀表板
export const ANALYTICS_PERMISSIONS = [
  ...new Set([...SALES_PERMISSIONS, ...SHORTAGE_PERMISSIONS, ...RECEIVABLE_PERMISSIONS]),
]

// 營運摘要（AI-01，儀表板的分頁）：有其中一個權限才顯示；後端另外依分析權限決定摘要包含哪些區塊
export const SUMMARY_PERMISSIONS = ['AI_SUMMARY_GENERATE', 'AI_SUMMARY_VIEW_ALL']

// 儀表板的分頁籤。resource 是資料來自哪一支分析 API（見 api/analytics.js），同一支 API 可以供好幾個分頁籤用。
// usesPeriod：這個分頁籤的數字會不會跟著所選期間變；不會的顯示「目前狀態」。
export const ANALYTICS_TABS = [
  {
    id: 'overview',
    label: '營運總覽',
    resource: 'overview',
    permissions: ['DASHBOARD_VIEW_ALL'],
    usesPeriod: true,
  },
  {
    // 沒有 resource：內容由營運摘要自己的 API 載入；期間用來產生新的摘要
    id: 'summary',
    label: '營運摘要',
    permissions: SUMMARY_PERMISSIONS,
    usesPeriod: true,
  },
  {
    id: 'sales',
    label: '接單與營收',
    resource: 'sales',
    permissions: SALES_PERMISSIONS,
    usesPeriod: true,
  },
  {
    id: 'customer-contribution',
    label: '客戶營收貢獻',
    resource: 'sales',
    permissions: SALES_PERMISSIONS,
    usesPeriod: true,
  },
  {
    id: 'item-contribution',
    label: '商品營收貢獻',
    resource: 'sales',
    permissions: SALES_PERMISSIONS,
    usesPeriod: true,
  },
  { id: 'backlog', label: '未出貨', resource: 'sales', permissions: SALES_PERMISSIONS },
  { id: 'shortage', label: '缺貨與履約', resource: 'shortage', permissions: SHORTAGE_PERMISSIONS },
  { id: 'suppliers', label: '供應商表現', resource: 'shortage', permissions: SHORTAGE_PERMISSIONS },
  {
    id: 'cooling',
    label: '交易降溫客戶',
    resource: 'cooling',
    permissions: SALES_PERMISSIONS,
    usesPeriod: true,
  },
  {
    id: 'receivable',
    label: '應收與逾期',
    resource: 'receivable',
    permissions: RECEIVABLE_PERMISSIONS,
  },
]

export const availableAnalyticsTabs = (hasPermission) =>
  ANALYTICS_TABS.filter((tab) => tab.permissions.some(hasPermission))

// ---- 營運總覽可以切換的圖表 ----
// tab：按「明細」會切到哪個分頁籤；resource：資料來自哪一支 API；
// time：這張圖的時間範圍（trend 固定近六個月、period 所選期間、today 目前狀態、six-months 近六個月）
export const CHARTS = [
  { id: 'trend', label: '接單與營收趨勢', tab: 'sales', resource: 'overview', time: 'trend' },
  { id: 'composition', label: '接單組成', tab: 'sales', resource: 'sales', time: 'trend' },
  {
    id: 'customer-contribution',
    label: '客戶營收貢獻',
    tab: 'customer-contribution',
    resource: 'sales',
    time: 'period',
  },
  {
    id: 'item-contribution',
    label: '商品營收貢獻',
    tab: 'item-contribution',
    resource: 'sales',
    time: 'period',
  },
  { id: 'backlog', label: '未出貨供應狀態', tab: 'backlog', resource: 'sales', time: 'today' },
  {
    id: 'suppliers',
    label: '供應商準時到貨率',
    tab: 'suppliers',
    resource: 'shortage',
    time: 'six-months',
  },
  { id: 'cooling', label: '客戶交易週期', tab: 'cooling', resource: 'cooling', time: 'today' },
  { id: 'receivable', label: '應收帳齡', tab: 'receivable', resource: 'receivable', time: 'today' },
]

// ---- 後端代碼的中文 ----
// 未出貨的供應狀態（後端 BacklogSupplyStatus）
export const SUPPLY_LABELS = {
  UNPLANNED: '缺料待處理',
  PURCHASE_DELAY_RISK: '採購延遲風險',
  PLANNED_NOT_ORDERED: '已規劃未下單',
  PARTIALLY_RECEIVED: '部分到貨',
  IN_TRANSIT: '採購在途',
  READY: '已備齊',
}
// 算缺料影響的兩種供應狀態，畫面用紅色標出
export const SHORTAGE_SUPPLY_STATUSES = ['UNPLANNED', 'PURCHASE_DELAY_RISK']

// 缺貨分析的風險原因（庫存風險、供應風險）
export const RISK_LABELS = {
  BELOW_SAFETY_STOCK: '低於安全庫存',
  BELOW_REORDER_POINT: '低於再訂購點',
  UNPLANNED_DEMAND: '需求尚未規劃',
  PO_NOT_APPROVED: '採購尚未核准',
  ARRIVAL_AFTER_DELIVERY: '到貨晚於交期',
  ARRIVAL_OVERDUE: '到貨逾期',
}

// 應收帳齡的分組
export const AGING_LABELS = {
  NOT_DUE: '尚未逾期',
  DAYS_1_30: '逾期 1–30 天',
  DAYS_31_60: '逾期 31–60 天',
  DAYS_61_90: '逾期 61–90 天',
  OVER_90: '逾期 91 天以上',
}

// ---- 營運摘要（AI-01）----
// 摘要狀態（後端 OperationalSummaryStatus），給 StatusTag 的 label、tone
export const SUMMARY_STATUS = {
  GENERATING: { label: '產生中', tone: 'info' },
  COMPLETED: { label: '已完成', tone: 'success' },
  FAILED: { label: '產生失敗', tone: 'danger' },
}

// 嚴重程度（後端 Severity）：高＝本週內要處理、中＝本月內要追蹤、低＝值得注意
export const SEVERITY_LABELS = {
  HIGH: { label: '高', tone: 'danger' },
  MEDIUM: { label: '中', tone: 'warning' },
  LOW: { label: '低', tone: 'neutral' },
}

// 建議行動的負責部門（後端 OwnerRole）
export const OWNER_ROLE_LABELS = {
  SALES: '業務',
  PURCHASING: '採購',
  WAREHOUSE: '倉管',
  FINANCE: '財務',
  MANAGEMENT: '營運主管',
}

// 摘要涵蓋的分析（後端 SummarySection）→ 營運儀表板的分頁，名稱用那個分頁的
// 後端依產生者看得到的分析決定涵蓋哪些，記在每份摘要的 sections
const SUMMARY_SECTION_TABS = {
  SALES: 'sales',
  SHORTAGE: 'shortage',
  CUSTOMER_COOLING: 'cooling',
  RECEIVABLE: 'receivable',
}

// 摘要涵蓋的分析名稱，例如「接單與營收、應收與逾期」
export const summaryCoverageText = (sections) =>
  (sections ?? [])
    .map((code) => ANALYTICS_TABS.find((t) => t.id === SUMMARY_SECTION_TABS[code])?.label ?? code)
    .join('、')

// 摘要的四組內容，依顯示順序；actions 會多標負責部門
export const SUMMARY_GROUPS = [
  { key: 'risks', label: '風險' },
  { key: 'recommendedActions', label: '建議行動' },
  { key: 'importantChanges', label: '重要變化' },
  { key: 'possibleCauses', label: '可能原因' },
]

// 摘要引用的來源（後端 SourceType）→ 站內詳情頁；沒有查看權限的只顯示文字
export const SUMMARY_SOURCE_LINKS = {
  CUSTOMER: { route: 'customerDetail', permission: 'CUSTOMER_VIEW' },
  ITEM: { route: 'companyItemDetail', permission: 'COMPANY_ITEM_VIEW' },
  SUPPLIER: { route: 'supplierDetail', permission: 'SUPPLIER_VIEW' },
  SALES_ORDER: { route: 'salesOrderDetail', permission: 'SO_VIEW' },
  PURCHASE_ORDER: { route: 'purchaseOrderDetail', permission: 'PO_VIEW' },
  RECEIVABLE: { route: 'receivableDetail', permission: 'RECEIVABLE_VIEW' },
}
