// 收貨入庫（WH-01）的顯示設定：待收貨清單、收貨單清單、逾期標記、收貨對話框的空白列。
// 數量都是採購單明細的單位。
import { formatFactor, unitLabel } from '@/config/companyItems'
import { formatDate, formatDateTime, todayDate } from '@/utils/format'

// 預計到貨日已過就在警示欄標「逾期」（清單左側的紅線已拿掉，其他清單沒有）。
// 後端沒有逾期資料，這是前端拿日期和今天比較。
export const isOverdue = (po) =>
  Boolean(po.expectedArrivalDate) && po.expectedArrivalDate < todayDate()

// 還能收的明細：已收齊或短收的明細未結量是 0，不能再收
export const openLines = (po) => (po?.lines ?? []).filter((l) => Number(l.openQuantity) > 0)

// 待收品項：第一行是第一項的品名與未結數量，第二行列出其餘品名
function openItemTexts(po, units) {
  const [first, ...rest] = openLines(po)
  if (!first) return { itemsText: '—', otherItemsText: '' }
  return {
    itemsText: `${first.itemName}・${formatFactor(first.openQuantity)} ${unitLabel(units, first.unit)}`,
    otherItemsText: rest.length
      ? `另 ${rest.length} 項：${rest.map((l) => l.itemName).join('、')}`
      : '',
  }
}

// 清單用的顯示列；units 用來把明細的單位代碼換成中文
export const toOpenPurchaseOrderRow = (po, units = []) => ({
  ...po,
  ...openItemTexts(po, units),
  supplierText: po.supplierName ?? '—',
  supplierCodeText: po.supplierCode ?? '',
  arrivalText: po.expectedArrivalDate ? formatDate(po.expectedArrivalDate) : '—',
  flags: isOverdue(po) ? ['OVERDUE'] : [],
})

// 待收貨清單（WH-01）：後端只提供分頁與排序，沒有搜尋和篩選（包括逾期），所以不分頁籤
export const openPurchaseOrdersList = {
  title: '待收貨',
  statusMap: 'po',
  paged: true,
  noSearch: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1000px',
  // 點欄位標題排序，交給後端，整份資料一起排；預設最該到的貨排最前面
  sortPlacement: 'header',
  sortFields: [
    { key: 'arrivalText', label: '預計到貨日', apiKey: 'expectedArrivalDate' },
    { key: 'poNumber', label: 'PO 編號' },
  ],
  defaultSort: { key: 'arrivalText', direction: 'asc' },
  tabs: [],
  columns: [
    { key: 'poNumber', label: 'PO 編號', type: 'doc', width: '150px' },
    { key: 'supplierText', label: '供應商', type: 'text', sub: 'supplierCodeText', width: '24%' },
    // 待收品項拿剩下的寬度；警示只有「逾期」一個標籤，固定窄一點，空白才不會出現在右邊各欄之間
    { key: 'itemsText', label: '待收品項', type: 'text', sub: 'otherItemsText' },
    { key: 'arrivalText', label: '預計到貨日', type: 'mono', align: 'right', width: '140px' },
    { key: 'flags', label: '警示', type: 'flags', width: '110px' },
    { key: 'status', label: '狀態', type: 'status', width: '110px' },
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
  paged: true,
  noSearch: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1050px',
  // 點欄位標題排序，交給後端
  sortPlacement: 'header',
  sortFields: [
    { key: 'receiptNumber', label: '收貨編號' },
    // 同一張採購單分次收的收貨單會排在一起
    { key: 'poNumber', label: 'PO 編號' },
    { key: 'receivedText', label: '到貨日', apiKey: 'receivedDate' },
    { key: 'postedAtText', label: '過帳時間', apiKey: 'postedAt' },
  ],
  defaultSort: { key: 'receiptNumber', direction: 'desc' },
  tabs: [],
  columns: [
    { key: 'receiptNumber', label: '收貨編號', type: 'doc', width: '170px' },
    { key: 'poNumber', label: 'PO 編號', type: 'mono', width: '150px' },
    { key: 'supplierText', label: '供應商', type: 'text', width: '26%' },
    { key: 'receivedText', label: '到貨日', type: 'mono', align: 'right', width: '130px' },
    { key: 'postedByText', label: '過帳人', type: 'text' },
    { key: 'postedAtText', label: '過帳時間', type: 'mono', align: 'right', width: '180px' },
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
