// 庫存的顯示設定：清單設定、異動與預留的中文標籤。數量全部是庫存基準單位。
import { formatFactor, unitLabel } from '@/config/companyItems'

// 清單用的顯示列：後端的 id 是公司料號；警示由前端依數字判斷（代碼見 status.js 的 flag）
export const toBalanceRow = (balance, units) => ({
  ...balance,
  id: balance.companyItemId,
  baseUnitText: unitLabel(units, balance.baseUnit),
  onHandText: formatFactor(balance.onHandQty),
  reservedText: formatFactor(balance.reservedQty),
  availableText: formatFactor(balance.availableQty),
  safetyStockText: formatFactor(balance.safetyStockBaseQty),
  flags: Number(balance.availableQty) < Number(balance.safetyStockBaseQty) ? ['LOW_STOCK'] : [],
})

export const inventoryList = {
  title: '庫存查詢',
  searchPlaceholder: '公司料號或品名',
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  countFooter: true, // 不分頁：底部放灰線與筆數，清單在卡片裡往下捲
  minTableWidth: '1050px',
  tabs: [
    { label: '全部' },
    // 筆數顏色同清單警示「低於安全庫存」（紅）
    { label: '低於安全庫存', filter: (row) => row.flags.includes('LOW_STOCK'), tone: 'danger' },
    { label: '有預留', filter: (row) => Number(row.reservedQty) > 0 },
  ],
  columns: [
    { key: 'itemCode', label: '公司料號・品名', type: 'doc', sub: 'name', width: '340px' },
    { key: 'baseUnitText', label: '基準單位', type: 'text', align: 'right', width: '100px' },
    { key: 'onHandText', label: '實體數量', type: 'num', width: '110px' },
    { key: 'reservedText', label: '有效預留', type: 'num', width: '110px' },
    { key: 'availableText', label: '可用庫存', type: 'num', width: '110px' },
    { key: 'safetyStockText', label: '安全庫存', type: 'num', width: '110px' },
    { key: 'flags', label: '警示', type: 'flags', width: '160px' },
  ],
  rowLink: (row) => ({ name: 'inventoryItem', params: { id: row.id } }),
}

// 異動類型（後端 InventoryTransactionType）
export const TRANSACTION_TYPE_LABELS = {
  OPENING_BALANCE: '期初',
  ADJUSTMENT: '調整',
  ADJUSTMENT_REVERSAL: '調整更正',
  GOODS_RECEIPT: '採購驗收',
  DELIVERY: '出貨',
}

// 這幾種異動的 sourceId 指向庫存調整，可以再查調整編號與說明
export const ADJUSTMENT_SOURCE_TYPES = ['OPENING_BALANCE', 'ADJUSTMENT', 'ADJUSTMENT_REVERSAL']

// 調整類型（後端 AdjustmentReasonType）
export const ADJUSTMENT_REASON_LABELS = {
  OPENING_BALANCE: '期初庫存',
  COUNT_DIFFERENCE: '盤點差異',
  DAMAGE: '損壞',
  OTHER: '其他',
}

// 新增調整的一行明細：數量一律填正數，用「增加／減少」決定正負
export const emptyAdjustmentLine = () => ({ companyItemId: null, direction: 'IN', quantity: null })

// 預留事件：依事件類型與來源組成一句話（後端 ReservationEventType、ReservationSourceType）
const RESERVATION_SOURCE_LABELS = {
  SO_APPROVAL: '訂單核准',
  SO_CANCELLATION: '餘量取消',
  PO_RECEIPT: '採購入庫補足',
}
const RESERVATION_EVENT_LABELS = {
  RESERVE: '預留',
  CONSUME: '出貨使用',
  RELEASE: '釋放',
}
export const reservationEventLabel = (event) =>
  event.eventType === 'CONSUME'
    ? RESERVATION_EVENT_LABELS.CONSUME
    : `${RESERVATION_SOURCE_LABELS[event.sourceType] ?? ''}${RESERVATION_EVENT_LABELS[event.eventType] ?? event.eventType}`

// 後端事件數量都是正數：預留增加，使用與釋放減少
export const reservationEventChange = (event) =>
  event.eventType === 'RESERVE' ? Number(event.quantity) : -Number(event.quantity)

// 數量變動：增加加「+」，減少本來就有「−」
export const formatChange = (value) => {
  const n = Number(value)
  return n > 0 ? `+${formatFactor(n)}` : `−${formatFactor(-n)}`
}
