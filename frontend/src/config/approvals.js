// 核准作業的顯示設定：申請類型中文、清單設定。
import { formatDateTime } from '@/utils/format'

// 核准目標類型（後端 ApprovalTargetType）
export const TARGET_TYPE_LABELS = {
  CUSTOMER: '客戶',
  SUPPLIER: '供應商',
  COMPANY_ITEM: '公司料號',
  CUSTOMER_ITEM_MAPPING: '客戶料號',
  CUSTOMER_PRICE: '客戶價格',
  STANDARD_PRICE: '標準售價',
  SALES_ORDER: '銷售訂單',
  SO_CANCELLATION: '餘量取消',
  PURCHASE_ORDER: '採購單',
}

export const targetTypeLabel = (type) => TARGET_TYPE_LABELS[type] ?? type

// 核准歷程的動作（後端 ApprovalActionType）
export const ACTION_LABELS = {
  SUBMIT: '送審',
  APPROVE: '核准',
  RETURN: '退回',
}

// 目標類型 → 詳情頁的路由；還沒有畫面的類型不提供連結
const TARGET_ROUTES = {
  CUSTOMER: (id) => ({ name: 'customerDetail', params: { id } }),
  SUPPLIER: (id) => ({ name: 'supplierDetail', params: { id } }),
  COMPANY_ITEM: (id) => ({ name: 'companyItemDetail', params: { id } }),
  CUSTOMER_ITEM_MAPPING: (id) => ({ name: 'customerItemMappingDetail', params: { id } }),
  SALES_ORDER: (id) => ({ name: 'salesOrderDetail', params: { id } }),
  PURCHASE_ORDER: (id) => ({ name: 'purchaseOrderDetail', params: { id } }),
}

export const targetRoute = (type, id) => TARGET_ROUTES[type]?.(id) ?? null

// 價格覆核的「退回」即為駁回：價格轉為已駁回、不能重新送審，要另外新增（後端 REJECTED）
// 客戶價格與標準售價都一樣（CustomerPriceApprovalHandler、StandardPriceApprovalHandler 的 onReturned）
export const isRejectOnly = (type) => type === 'CUSTOMER_PRICE' || type === 'STANDARD_PRICE'

export const actionLabel = (action, type) =>
  action === 'RETURN' && isRejectOnly(type) ? '駁回' : (ACTION_LABELS[action] ?? action)

// 詳情頁「待核准」卡片的審核類別。只有草稿或已退回的資料能送審（後端），所以主檔一律是新資料
const REVIEW_SUBJECTS = {
  CUSTOMER: '新客戶',
  SUPPLIER: '新供應商',
  COMPANY_ITEM: '新公司料號',
  CUSTOMER_ITEM_MAPPING: '新客戶料號',
  CUSTOMER_PRICE: '客戶價格',
  STANDARD_PRICE: '標準售價',
  SALES_ORDER: '銷售訂單',
  SO_CANCELLATION: '餘量取消',
  PURCHASE_ORDER: '採購單',
}

// 例如「新客戶・第 1 輪」「新客戶・退回後重新送審（第 2 輪）」
export const reviewKind = (type, roundNo) =>
  `${REVIEW_SUBJECTS[type] ?? targetTypeLabel(type)}・${
    roundNo > 1 ? `退回後重新送審（第 ${roundNo} 輪）` : '第 1 輪'
  }`

// 核准紀錄：一輪的結果看這一輪最後一個動作；只有送審就是還在等核准
const ROUND_RESULTS = {
  SUBMIT: { text: '待核准', tone: 'pending' },
  APPROVE: { text: '已核准', tone: 'approved' },
  RETURN: { text: '已退回', tone: 'returned' },
}

export const roundResult = (lastAction, type) =>
  lastAction === 'RETURN' && isRejectOnly(type)
    ? { text: '已駁回', tone: 'returned' }
    : (ROUND_RESULTS[lastAction] ?? { text: lastAction, tone: 'pending' })

// 清單用的顯示列
export const toApprovalRow = (request) => ({
  ...request,
  typeText: targetTypeLabel(request.targetType),
  creatorText: `建立者 ${request.targetCreator?.name ?? '—'}`,
  submitterName: request.submitter?.name ?? '—',
  submittedAtText: formatDateTime(request.submittedAt),
})

export const approvalsList = {
  title: '核准作業',
  statusMap: 'approval',
  // 後端分頁：GET /approval-requests/my-pending 只能翻頁與排序（預設送審早的在前），
  // 沒有搜尋和類型篩選，所以不放搜尋框和分頁籤
  paged: true,
  noSearch: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1000px',
  // 點欄位標題排序，由後端排；預設同後端：送審早的在前
  sortPlacement: 'header',
  sortFields: [{ key: 'submittedAtText', label: '送審時間', apiKey: 'submittedAt' }],
  defaultSort: { key: 'submittedAtText', direction: 'asc' },
  tabs: [],
  columns: [
    { key: 'typeText', label: '申請類型', type: 'tag', width: '156px' },
    { key: 'targetLabel', label: '目標', type: 'doc', sub: 'creatorText', width: '570px' },
    { key: 'submitterName', label: '送審者', type: 'text', width: '110px' },
    { key: 'roundNo', label: '輪次', type: 'num', width: '80px', grow: false },
    // 寬度比內容多一點，和送審者、輪次的間距才會差不多
    {
      key: 'submittedAtText',
      label: '送審時間',
      type: 'mono',
      align: 'right',
      width: '230px',
      grow: false,
    },
  ],
  // 一律經轉址頁開資料頁，在資料頁核准（價格與餘量取消會先查出所屬的資料）
  rowLink: (row) => ({
    name: 'approvalTarget',
    params: { type: row.targetType, id: row.targetId },
  }),
}
