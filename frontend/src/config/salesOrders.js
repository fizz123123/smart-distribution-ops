// 銷售訂單的顯示設定：代碼中文、清單設定、可用操作。
import { by } from '@/utils/filters'
import { formatDate } from '@/utils/format'

// 建立管道（後端 SalesOrderChannel）
export const CHANNEL_LABELS = { WEB: '網頁', LINE_AI: 'LINE AI' }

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
  requestedDateText: order.requestedDeliveryDate ? formatDate(order.requestedDeliveryDate) : '—',
})

export const salesOrdersList = {
  title: '銷售管理',
  description: '銷售訂單（SO）。業務主管核准後才會預留庫存。',
  searchPlaceholder: 'SO 編號、客戶單號或客戶',
  primaryAction: '新增訂單',
  statusMap: 'so',
  tabs: [
    { label: '全部' },
    { label: '草稿・退回', filter: by('status', 'DRAFT', 'RETURNED') },
    { label: '待核准', filter: by('status', 'PENDING_APPROVAL') },
    { label: '已核准', filter: by('status', 'APPROVED') },
    { label: '已結案', filter: by('status', 'CLOSED') },
    { label: '已放棄', filter: by('status', 'CANCELLED') },
  ],
  columns: [
    { key: 'soNumber', label: 'SO 編號', type: 'doc', sub: 'orderNumberText' },
    { key: 'customerText', label: '客戶', type: 'text', sub: 'customerCodeText' },
    { key: 'salesText', label: '負責業務', type: 'text' },
    { key: 'requestedDateText', label: '要求交期', type: 'mono' },
    { key: 'totalAmount', label: '含稅總額', type: 'money' },
    { key: 'status', label: '狀態', type: 'status' },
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
    approve: status === 'PENDING_APPROVAL' && can('SO_APPROVE'),
    requestCancellation: status === 'APPROVED' && can('SO_CANCELLATION_CREATE'),
    // 轉採購單由採購負責（docs/11：建立關聯 PO 草稿），還要有尚待規劃的數量
    transferToPurchase:
      status === 'APPROVED' &&
      can('PO_CREATE') &&
      (order.lines ?? []).some((l) => Number(l.supply?.unplannedQty) > 0),
  }
}

/**
 * 餘量取消視窗的明細：可取消量＝基準數量－已出貨－已取消（文件 11 號 §5），換回訂購單位並無條件捨去到單位允許的小數位。
 * 只回傳還能取消的明細；送出時後端會再檢查一次。
 */
export function cancellableLines(order, units) {
  const toOrderUnit = (baseQty, line) => Number(baseQty) / Number(line.conversionFactor)
  return order.lines
    .map((line) => {
      const decimals = units?.find((u) => u.code === line.unit)?.decimalPlaces ?? 0
      const shipped = Number(line.supply?.shippedQty ?? 0)
      const cancelled = Number(line.supply?.cancelledQty ?? 0)
      const scale = 10 ** decimals
      const remaining = toOrderUnit(Number(line.baseQty) - shipped - cancelled, line)
      return {
        id: line.id,
        lineNo: line.lineNo,
        customerItemCode: line.customerItemCode,
        unit: line.unit,
        decimals,
        quantity: Number(line.quantity),
        shipped: toOrderUnit(shipped, line),
        cancelled: toOrderUnit(cancelled, line),
        cancellable: Math.floor(remaining * scale + 1e-9) / scale,
      }
    })
    .filter((line) => line.cancellable > 0)
}

/**
 * 詳情頁上方的進度條：建立 → 送審 → 核准 → 結案（SAL-02）。
 * state：done 已完成、current 進行中、bad 退回或放棄、off 不會再走到、todo 還沒到。
 * 後端只有建立、送審、核准時間；退回與結案沒有時間，只顯示說明文字。
 */
export function salesOrderSteps(order) {
  const status = order.status
  const submitStep = {
    DRAFT: { label: '送審', state: 'current', note: '資料確認後送審' },
    RETURNED: { label: '已退回', state: 'bad', note: '請修改後重新送審' },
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

// 金額換成「分」的整數再算，避免小數誤差；四捨五入同後端 HALF_UP（金額都是正數）
const toCents = (value) => Math.round(Number(value) * 100)
const lineCents = (quantity, price) =>
  Math.round((Math.round(Number(quantity) * 1000) * Math.round(Number(price) * 10000)) / 1e5)

/**
 * 已核准的餘量取消，在訂單內容的明細下面用紅字列出（SAL-02），依核准時間排序。
 * 取消數量的單位是該筆明細的訂購單位，單價用訂單的價格快照。
 */
export function cancelledRows(order, cancellations) {
  const lines = new Map(order.lines.map((l) => [l.id, l]))
  return (cancellations ?? [])
    .filter((c) => c.status === 'APPROVED')
    .sort((a, b) => String(a.approvedAt).localeCompare(String(b.approvedAt)))
    .flatMap((c) =>
      c.lines.map((cl) => {
        const line = lines.get(cl.salesOrderLineId)
        const price = line?.unitPriceExcludingTax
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
          unitPrice: price,
          amount: price == null ? null : lineCents(cl.quantity, price) / 100,
        }
      }),
    )
}

/**
 * 扣掉已核准取消後的金額。後端沒有提供，這裡依後端 SalesOrderAmounts 的規則試算：
 * 明細小計到分，表頭未稅加總後四捨五入到元，稅額 ＝ 未稅 × 5% 四捨五入到元。
 * 實際應收依每次出貨計算，可能和這裡差到 1 元。
 */
export function amountsAfterCancellation(order, rows) {
  const cancelledCents = rows.reduce(
    (sum, r) => sum + (r.amount == null ? 0 : toCents(r.amount)),
    0,
  )
  const lineSumCents = order.lines.reduce(
    (sum, l) => sum + (l.lineAmountExcludingTax == null ? 0 : toCents(l.lineAmountExcludingTax)),
    0,
  )
  const untaxed = Math.round((lineSumCents - cancelledCents) / 100)
  const tax = Math.round((untaxed * 5) / 100)
  return { cancelled: cancelledCents / 100, untaxed, tax, total: untaxed + tax }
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
export const emptyLine = () => ({ customerItemMappingId: null, quantity: undefined, unit: '' })

// 數量的小數位要符合單位（例如「支」不允許小數），單位清單由 GET /units 取得
export const decimalsOf = (units, code) => units?.find((u) => u.code === code)?.decimalPlaces ?? 3
