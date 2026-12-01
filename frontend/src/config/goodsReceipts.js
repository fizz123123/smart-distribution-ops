// 收貨入庫（WH-01）的顯示設定：待收貨清單、收貨單清單、逾期標記、收貨對話框的空白列。
// 數量都是採購單明細的單位。
import { formatDate, formatDateTime, todayDate } from '@/utils/format'

// 預計到貨日已過就標「逾期」（清單左側紅線與警示欄）。
// 後端沒有逾期資料，這是前端拿日期和今天比較，依使用者決定保留（2026-11-11）。
export const isOverdue = (po) =>
  Boolean(po.expectedArrivalDate) && po.expectedArrivalDate < todayDate()

// 清單用的顯示列
export const toOpenPurchaseOrderRow = (po) => ({
  ...po,
  supplierText: po.supplierName ?? '—',
  supplierCodeText: po.supplierCode ?? '',
  arrivalText: po.expectedArrivalDate ? formatDate(po.expectedArrivalDate) : '—',
  flags: isOverdue(po) ? ['OVERDUE'] : [],
})

// 還能收的明細：已收齊或短收的明細未結量是 0，不能再收
export const openLines = (po) => (po?.lines ?? []).filter((l) => Number(l.openQuantity) > 0)

// 待收貨清單（WH-01）：後端只提供分頁與排序，沒有搜尋和篩選（包括逾期），所以不分頁籤
export const openPurchaseOrdersList = {
  title: '待收貨',
  description:
    '還有數量待收的採購單。依採購單驗收到貨，分別登錄合格、損壞與規格不符數量；只有合格數量入庫。',
  statusMap: 'po',
  paged: true,
  noSearch: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1000px',
  // 排序交給後端，整份資料一起排；預設最該到的貨排最前面
  sortFields: [
    { label: '預計到貨日', key: 'expectedArrivalDate', asc: '早→晚', desc: '晚→早' },
    { label: 'PO 編號', key: 'poNumber', asc: '舊→新', desc: '新→舊' },
  ],
  defaultSort: { key: 'expectedArrivalDate', direction: 'asc' },
  tabs: [],
  columns: [
    { key: 'poNumber', label: 'PO 編號', type: 'doc', width: '170px' },
    { key: 'supplierText', label: '供應商', type: 'text', sub: 'supplierCodeText', width: '30%' },
    { key: 'arrivalText', label: '預計到貨日', type: 'mono', width: '140px' },
    { key: 'status', label: '狀態', type: 'status', width: '110px' },
    { key: 'flags', label: '警示', type: 'flags' },
  ],
}

// 收貨單清單用的顯示列
export const toGoodsReceiptRow = (receipt) => ({
  ...receipt,
  supplierText: receipt.supplierName ?? '—',
  receivedText: formatDate(receipt.receivedDate),
  postedByText: receipt.postedByName ?? '—',
  postedAtText: formatDateTime(receipt.postedAt),
})

// 收貨單清單：後端只能翻頁與排序（沒有供應商、日期、單號查詢），預設新的在前
export const goodsReceiptsList = {
  title: '收貨單',
  description: '每次已過帳的收貨。過帳後不能修改或刪除；點收貨編號看每一行的數量與異常原因。',
  paged: true,
  noSearch: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1050px',
  sortFields: [
    { label: '收貨編號', key: 'receiptNumber', asc: '舊→新', desc: '新→舊' },
    { label: '到貨日', key: 'receivedDate', asc: '早→晚', desc: '晚→早' },
    // 同一張採購單分次收的收貨單會排在一起
    { label: 'PO 編號', key: 'poNumber', asc: '舊→新', desc: '新→舊' },
  ],
  defaultSort: { key: 'receiptNumber', direction: 'desc' },
  tabs: [],
  columns: [
    { key: 'receiptNumber', label: '收貨編號', type: 'doc', width: '170px' },
    { key: 'poNumber', label: 'PO 編號', type: 'mono', width: '150px' },
    { key: 'supplierText', label: '供應商', type: 'text', width: '26%' },
    { key: 'receivedText', label: '到貨日', type: 'mono', width: '130px' },
    { key: 'postedByText', label: '過帳人', type: 'text' },
    { key: 'postedAtText', label: '過帳時間', type: 'mono', width: '180px' },
  ],
  rowLink: (row) => ({ name: 'goodsReceiptDetail', params: { id: row.id } }),
}

// 收貨對話框的一行：實收、合格自己填；損壞與規格不符預設 0
export const emptyReceiptLine = (line) => ({
  line,
  receivedQuantity: undefined,
  acceptedQuantity: undefined,
  damagedQuantity: 0,
  nonconformingQuantity: 0,
  exceptionReason: '',
  touched: false,
})
