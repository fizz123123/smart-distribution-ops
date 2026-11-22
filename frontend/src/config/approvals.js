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
export const isRejectOnly = (type) => type === 'CUSTOMER_PRICE'

export const actionLabel = (action, type) =>
  action === 'RETURN' && isRejectOnly(type) ? '駁回' : (ACTION_LABELS[action] ?? action)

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
    { label: '客戶價格', filter: by('targetType', 'CUSTOMER_PRICE') },
  ],
  columns: [
    { key: 'targetLabel', label: '目標', type: 'doc', sub: 'creatorText', width: '32%' },
    { key: 'typeText', label: '申請類型', type: 'tag' },
    { key: 'submitterName', label: '送審者', type: 'text' },
    { key: 'submittedAtText', label: '送審時間', type: 'mono' },
    { key: 'roundNo', label: '輪次', type: 'num' },
  ],
  rowLink: (row) => ({ name: 'approvalDetail', params: { id: row.id } }),
}
