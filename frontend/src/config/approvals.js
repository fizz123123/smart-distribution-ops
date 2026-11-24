// 核准作業的顯示設定：申請類型中文、清單設定。
import { by } from '@/utils/filters'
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

// 在資料詳情頁直接核准的類型（目前全部類型）
const REVIEW_ON_TARGET_PAGE = new Set([
  'CUSTOMER',
  'COMPANY_ITEM',
  'CUSTOMER_ITEM_MAPPING',
  'CUSTOMER_PRICE',
  'STANDARD_PRICE',
  'SALES_ORDER',
  'SO_CANCELLATION',
  'PURCHASE_ORDER',
])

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
  description: '集中處理你有權核准的申請；你建立或送審的資料不會出現在這裡。',
  searchPlaceholder: '目標、建立者或送審者',
  statusMap: 'approval',
  tabs: [
    { label: '全部' },
    { label: '客戶', filter: by('targetType', 'CUSTOMER') },
    { label: '供應商', filter: by('targetType', 'SUPPLIER') },
    { label: '商品與客戶料號', filter: by('targetType', 'COMPANY_ITEM', 'CUSTOMER_ITEM_MAPPING') },
    { label: '價格', filter: by('targetType', 'CUSTOMER_PRICE', 'STANDARD_PRICE') },
    { label: '銷售訂單與取消', filter: by('targetType', 'SALES_ORDER', 'SO_CANCELLATION') },
    { label: '採購單', filter: by('targetType', 'PURCHASE_ORDER') },
  ],
  columns: [
    { key: 'targetLabel', label: '目標', type: 'doc', sub: 'creatorText', width: '32%' },
    { key: 'typeText', label: '申請類型', type: 'tag' },
    { key: 'submitterName', label: '送審者', type: 'text' },
    { key: 'submittedAtText', label: '送審時間', type: 'mono' },
    { key: 'roundNo', label: '輪次', type: 'num' },
  ],
  // 在資料頁核准的類型經轉址頁開資料頁（價格會先查出所屬的客戶料號或商品），其他類型仍進申請詳情
  rowLink: (row) =>
    REVIEW_ON_TARGET_PAGE.has(row.targetType)
      ? { name: 'approvalTarget', params: { type: row.targetType, id: row.targetId } }
      : { name: 'approvalDetail', params: { id: row.id } },
}
