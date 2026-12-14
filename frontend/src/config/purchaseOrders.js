// 採購單的顯示設定：清單設定、可用操作、進度條。
import { formatDate } from '@/utils/format'

// 清單用的顯示列
export const toPurchaseOrderRow = (po) => ({
  ...po,
  supplierText: po.supplierName ?? '—',
  supplierCodeText: po.supplierCode ?? '',
  creatorText: po.createdByName ?? '—',
  arrivalText: po.expectedArrivalDate ? formatDate(po.expectedArrivalDate) : '—',
})

// 分頁依 12 號文件 PUR-01「採購規劃、待核准、在途與結案」，「全部」放第一個（預設），其餘分組方式同客戶清單
export const purchaseOrdersList = {
  title: '採購管理',
  searchPlaceholder: 'PO 編號',
  statusMap: 'po',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  minTableWidth: '1050px',
  // 點欄位標題排序，由後端排。沒點時用後端預設：建立時間新的在前
  sortPlacement: 'header',
  sortFields: [
    { key: 'poNumber', label: 'PO 編號' },
    { key: 'arrivalText', label: '預計到貨', apiKey: 'expectedArrivalDate' },
  ],
  tabs: [
    { label: '全部' },
    { label: '已下單', status: 'APPROVED', groupStart: true },
    { label: '部分到貨', status: 'PARTIALLY_RECEIVED' },
    { label: '已結案', status: 'CLOSED' },
    { label: '已取消', status: 'CANCELLED' },
    { label: '草稿', status: 'DRAFT', groupStart: true },
    { label: '已退回', status: 'RETURNED' },
    { label: '待核准', status: 'PENDING_APPROVAL' },
  ],
  columns: [
    { key: 'poNumber', label: 'PO 編號', type: 'doc', width: '156px' },
    { key: 'supplierText', label: '供應商', type: 'text', sub: 'supplierCodeText', width: '230px' },
    { key: 'creatorText', label: '建立人', type: 'text', width: '110px' },
    { key: 'arrivalText', label: '預計到貨', type: 'mono', align: 'right', width: '126px' },
    { key: 'untaxedAmount', label: '未稅總額', type: 'money', width: '136px' },
    { key: 'status', label: '狀態', type: 'status', width: '100px' },
  ],
  rowLink: (row) => ({ name: 'purchaseOrderDetail', params: { id: row.id } }),
}

/**
 * 採購單在目前狀態下、目前使用者能做哪些操作（PUR-01、PUR-02）。清單的「⋯」選單和詳情頁共用。
 * 依後端規則：草稿與退回可送審、放棄；核准與退回走核准作業；
 * 已下單且還沒收貨可以取消，部分到貨可以短收結案；核准後才有正式 PDF。
 */
export function purchaseOrderActions(po, authStore) {
  if (!po) return {}
  const status = po.status
  const can = (permission) => authStore.hasPermission(permission)
  const draftLike = ['DRAFT', 'RETURNED'].includes(status)
  return {
    edit: draftLike && can('PO_UPDATE'),
    submit: draftLike && can('PO_SUBMIT'),
    cancelDraft: draftLike && can('PO_UPDATE'),
    // 待核准時採購主管在詳情頁直接核准（不能核准自己的，後端會擋）
    approve: status === 'PENDING_APPROVAL' && can('PO_APPROVE'),
    cancel: status === 'APPROVED' && can('PO_CLOSE'),
    closeShort: status === 'PARTIALLY_RECEIVED' && can('PO_CLOSE'),
    document: !!po.approvedAt && can('PO_DOCUMENT_VIEW'),
  }
}

// 清單「⋯」選單的項目
export function purchaseOrderMenuItems(po, authStore) {
  const actions = purchaseOrderActions(po, authStore)
  return [
    actions.submit && {
      key: 'submit',
      label: po.status === 'RETURNED' ? '重新送審' : '送審',
      icon: 'send',
    },
    actions.cancelDraft && { key: 'cancelDraft', label: '放棄草稿', icon: 'trash', danger: true },
  ].filter(Boolean)
}

/**
 * 詳情頁上方的進度條：建立 → 送審 → 核准下單 → 結案（PUR-02），畫法同銷售訂單。
 * state：done 已完成、current 進行中、bad 退回或取消、off 不會再走到、todo 還沒到。
 * 草稿被放棄與已下單後取消都是 CANCELLED，用有沒有核准時間分辨。
 */
export function purchaseOrderSteps(po) {
  const status = po.status
  const approved = !!po.approvedAt
  const submitStep =
    {
      DRAFT: { label: '送審', state: 'current', note: '資料確認後送審' },
      RETURNED: { label: '已退回', state: 'bad', note: '請修改後重新送審' },
    }[status] ??
    (status === 'CANCELLED' && !approved
      ? { label: '已放棄', state: 'bad' }
      : { label: '送審', state: 'done', time: po.submittedAt })
  const approveStep =
    {
      PENDING_APPROVAL: { state: 'current', note: '等待採購主管核准' },
    }[status] ??
    (approved
      ? { state: 'done', time: po.approvedAt }
      : { state: status === 'CANCELLED' ? 'off' : 'todo' })
  const closeStep =
    {
      APPROVED: { label: '結案', state: 'todo', note: '全部到貨或短收結案後' },
      PARTIALLY_RECEIVED: { label: '結案', state: 'current', note: '部分到貨' },
      CLOSED: { label: '結案', state: 'done', time: po.shortClose?.at },
    }[status] ??
    (status === 'CANCELLED'
      ? approved
        ? { label: '已取消', state: 'bad', time: po.cancellation?.at }
        : { label: '結案', state: 'off' }
      : { label: '結案', state: 'todo' })
  return [
    { key: 'create', label: '建立', state: 'done', time: po.createdAt },
    { key: 'submit', ...submitStep },
    { key: 'approve', label: '核准下單', ...approveStep },
    { key: 'close', ...closeStep },
  ]
}

// 空白的明細列；source 是關聯的訂單明細（一般補庫為 null），historyPrice 是帶入的最近一次核准單價
export const emptyPurchaseLine = () => ({
  companyItemId: null,
  source: null,
  quantity: undefined,
  unit: '',
  unitPriceExcludingTax: undefined,
  historyPrice: null,
})

// 把明細加進現有草稿時要整份送出（PUT 是整份取代），原本的明細照原樣轉成送出格式；
// 「轉採購單」（銷售訂單詳情）與採購需求的「加入現有草稿」共用
export const purchaseLinesForUpdate = (po) =>
  po.lines.map((l) => ({
    companyItemId: l.companyItemId,
    salesOrderLineId: l.source?.salesOrderLineId ?? null,
    quantity: Number(l.quantity),
    unit: l.unit,
    unitPriceExcludingTax: l.unitPriceExcludingTax == null ? null : Number(l.unitPriceExcludingTax),
  }))

// 可以再加明細的採購單：草稿與已退回（後端只允許這兩種狀態修改）
export const EDITABLE_PO_STATUSES = ['DRAFT', 'RETURNED']
