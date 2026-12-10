// 銷售訂單的顯示設定：代碼中文、清單設定、可用操作。
import { formatDate } from '@/utils/format'

// 交貨方式（後端 DeliveryMethod，文件稱「外送」）：貨運時送審要有地址、收貨聯絡人與電話
export const DELIVERY_METHOD_LABELS = { DELIVERY: '貨運', CUSTOMER_PICKUP: '客戶自取' }

// 供應狀態（核准後才有值，皆為庫存基準單位）
// 順序：手上有多少、還缺多少、採購進度、出貨進度、取消；「尚待規劃」沿用後端訊息的用詞
export const SUPPLY_COLUMNS = [
  { key: 'reservedQty', label: '庫存預留' },
  { key: 'unplannedQty', label: '尚待規劃' },
  { key: 'plannedNotOrderedQty', label: '採購待下單' },
  { key: 'inTransitQty', label: '採購在途' },
  // 已排進出貨單、還沒過帳的數量，包含在庫存預留裡（後端算好，前端直接顯示）
  { key: 'deliveringQty', label: '排定出貨' },
  { key: 'shippedQty', label: '已出貨' },
  { key: 'cancelledQty', label: '已取消' },
]

// 清單用的顯示列
export const toSalesOrderRow = (order) => ({
  ...order,
  customerText: order.customerName,
  customerCodeText: order.customerCode,
  orderNumberText: order.customerOrderNumber ? `客戶單號 ${order.customerOrderNumber}` : '',
  salesText: order.responsibleSalesName ?? '—',
  // 清單給的是明細中最早的交期（earliestDeliveryDate）；尚無明細交期時是表頭的要求交期
  requestedDateText: order.earliestDeliveryDate ? formatDate(order.earliestDeliveryDate) : '—',
})

export const salesOrdersList = {
  title: '銷售訂單',
  searchPlaceholder: 'SO 編號或客戶單號',
  primaryAction: '新增訂單',
  statusMap: 'so',
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  minTableWidth: '1050px',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 點欄位標題排序，由後端排。沒點時用後端預設：下單日新的在前（清單沒有下單日這欄）。
  // 要求交期是後端算的「明細中最早的交期」，後端不能依它排序
  sortPlacement: 'header',
  sortFields: [{ key: 'soNumber', label: 'SO 編號' }],
  tabs: [
    { label: '全部' },
    { label: '已核准', status: 'APPROVED', groupStart: true },
    { label: '已結案', status: 'CLOSED' },
    { label: '已放棄', status: 'CANCELLED' },
    { label: '草稿', status: 'DRAFT', groupStart: true },
    { label: '已退回', status: 'RETURNED' },
    { label: '待核准', status: 'PENDING_APPROVAL' },
  ],
  columns: [
    { key: 'soNumber', label: 'SO 編號', type: 'doc', sub: 'orderNumberText', width: '170px' },
    // 客戶不設寬度，拿剩下的空間（名稱較長）；負責業務放在金額後面、狀態前面，只是人名，固定窄一點、跟右邊各欄一樣靠右
    { key: 'customerText', label: '客戶', type: 'text', sub: 'customerCodeText' },
    { key: 'requestedDateText', label: '要求交期', type: 'mono', align: 'right', width: '130px' },
    { key: 'totalAmount', label: '含稅總額', type: 'money', width: '140px' },
    { key: 'salesText', label: '負責業務', type: 'text', align: 'right', width: '120px' },
    { key: 'status', label: '狀態', type: 'status', width: '110px' },
  ],
  rowLink: (row) => ({ name: 'salesOrderDetail', params: { id: row.id } }),
}

/**
 * 訂單在目前狀態下、目前使用者能做哪些操作（SAL-01、SAL-02）。清單的「⋯」選單和詳情頁共用。
 * 依後端規則：草稿與退回可修改、送審、放棄；核准與退回走核准作業；核准後可申請未出貨餘量取消。
 */
export function salesOrderActions(order, authStore) {
  if (!order) return {}
  const status = order.status
  const can = (permission) => authStore.hasPermission(permission)
  const draftLike = ['DRAFT', 'RETURNED'].includes(status)
  return {
    edit: draftLike && can('SO_UPDATE'),
    submit: draftLike && can('SO_SUBMIT'),
    cancel: draftLike && can('SO_UPDATE'),
    // 待核准時業務主管在詳情頁直接核准；待核准的餘量取消也在這頁核准（不能核准自己的，後端會擋）
    approve: status === 'PENDING_APPROVAL' && can('SO_APPROVE'),
    reviewCancellation: status === 'APPROVED' && can('SO_CANCELLATION_APPROVE'),
    requestCancellation: status === 'APPROVED' && can('SO_CANCELLATION_CREATE'),
    // 訂單確認單（PDF）：後端只給已核准、已結案的訂單，看得到詳情（SO_VIEW）就能下載
    confirmation: ['APPROVED', 'CLOSED'].includes(status),
    // 通知出貨由業務負責（docs/11 §7），只限已核准的訂單
    notifyDelivery: status === 'APPROVED' && can('DO_CREATE'),
    // 轉採購單由採購負責（docs/11：建立關聯 PO 草稿），還要有尚待規劃的數量
    transferToPurchase:
      status === 'APPROVED' &&
      can('PO_CREATE') &&
      (order.lines ?? []).some((l) => Number(l.supply?.unplannedQty) > 0),
  }
}

/**
 * 詳情頁上方的進度條：建立 → 送審 → 核准 → 結案（SAL-02）。
 * state：done 已完成、current 進行中、bad 退回或放棄、off 不會再走到、todo 還沒到。
 * 建立、送審、核准的時間來自訂單；退回時間由頁面從核准紀錄取最近一次退回（returnedAt），
 * 結案後端沒有時間，只顯示說明文字。
 */
export function salesOrderSteps(order, { returnedAt = null } = {}) {
  const status = order.status
  const submitStep = {
    DRAFT: { label: '送審', state: 'current', note: '資料確認後送審' },
    RETURNED: { label: '已退回', state: 'bad', time: returnedAt, note: '請修改後重新送審' },
    CANCELLED: { label: '已放棄', state: 'bad' },
  }[status] ?? { label: '送審', state: 'done', time: order.submittedAt }
  const approveStep = {
    PENDING_APPROVAL: { state: 'current', note: '等待業務主管核准' },
    APPROVED: { state: 'done', time: order.approvedAt },
    CLOSED: { state: 'done', time: order.approvedAt },
    CANCELLED: { state: 'off' },
  }[status] ?? { state: 'todo' }
  const closeStep = {
    APPROVED: { state: 'todo', note: '出貨或取消完成後' },
    CLOSED: { state: 'done' },
    CANCELLED: { state: 'off' },
  }[status] ?? { state: 'todo' }
  return [
    { key: 'create', label: '建立', state: 'done', time: order.createdAt },
    { key: 'submit', ...submitStep },
    { key: 'approve', label: '核准', ...approveStep },
    { key: 'close', label: '結案', ...closeStep },
  ]
}

/**
 * 已核准的餘量取消，在訂單內容的明細下面用紅字列出（SAL-02），依核准時間排序。
 * 取消數量的單位是該筆明細的訂購單位，單價是訂單的價格快照。
 * 金額不在前端算：取消後的金額用後端的有效金額（effective*），見訂單詳情頁的合計。
 */
export function cancelledRows(order, cancellations) {
  const lines = new Map(order.lines.map((l) => [l.id, l]))
  return (cancellations ?? [])
    .filter((c) => c.status === 'APPROVED')
    .sort((a, b) => String(a.approvedAt).localeCompare(String(b.approvedAt)))
    .flatMap((c) =>
      c.lines.map((cl) => {
        const line = lines.get(cl.salesOrderLineId)
        return {
          key: `${c.id}-${cl.id}`,
          cancellationNumber: c.cancellationNumber,
          approvedAt: c.approvedAt,
          lineNo: cl.lineNo,
          customerItemCode: cl.customerItemCode,
          quantity: cl.quantity,
          unit: cl.unit,
          baseQty: cl.baseQty,
          baseUnit: line?.baseUnit,
          unitPrice: line?.unitPriceExcludingTax,
        }
      }),
    )
}

// 清單「⋯」選單的項目（編輯要用詳情資料，所以在詳情頁做）
export function salesOrderMenuItems(order, authStore) {
  const actions = salesOrderActions(order, authStore)
  return [
    actions.submit && {
      key: 'submit',
      label: order.status === 'RETURNED' ? '重新送審' : '送審',
      icon: 'send',
    },
    actions.cancel && { key: 'cancel', label: '放棄草稿', icon: 'trash', danger: true },
  ].filter(Boolean)
}

// 空白的明細列
export const emptyLine = () => ({
  customerItemMappingId: null,
  quantity: undefined,
  unit: '',
  requestedUnitPrice: undefined, // 業務調整後的未稅單價；沒調整就用後端帶入的底價
  requestedDeliveryDate: null, // 這一行自己的交期；沒填就沿用表頭的要求交期
})

// 數量的小數位要符合單位（例如「支」不允許小數），單位清單由 GET /units 取得
export const decimalsOf = (units, code) => units?.find((u) => u.code === code)?.decimalPlaces ?? 3
