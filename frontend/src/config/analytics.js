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
export function formatSignedMoney(value) {
  if (value === null || value === undefined) {
    return formatMoney(value)
  }
  return `${Number(value) > 0 ? '+' : ''}${formatMoney(value)}`
}

// 比較的方向，決定顏色與箭頭：up、down、flat
export function changeDirection(change) {
  const n = Number(change)
  if (n > 0) return 'up'
  if (n < 0) return 'down'
  return 'flat'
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
