// 應收帳款（FIN-01）的顯示設定：清單設定、到期標記、可用操作、進度條。
// 金額與到期狀態都由後端計算，前端只顯示。
import { formatDate } from '@/utils/format'

// 到期狀態（後端 DueStatus，每次依今天判斷）：逾期紅色、7 天內到期橘色；已收清時是 null
export const DUE_TONES = { OVERDUE: 'danger', DUE_SOON: 'warning' }

// 外部發票號碼：2 個英文字母加 8 位數字，同後端檢查（ReceivableServiceImpl）
export const INVOICE_NUMBER_PATTERN = /^[A-Z]{2}\d{8}$/
export const INVOICE_NUMBER_HINT = '發票號碼須為 2 個英文字母加 8 位數字，例如：AB12345678。'

// 清單用的顯示列；警示欄顯示後端的到期狀態（逾期、即將到期），逾期的列左側另畫紅線（ListPage 的 OVERDUE 標記）
export const toReceivableRow = (receivable) => ({
  ...receivable,
  invoiceText: receivable.externalInvoiceNumber ? `發票 ${receivable.externalInvoiceNumber}` : '',
  customerText: receivable.customerName ?? '—',
  customerCodeText: receivable.customerCode ?? '',
  soText: receivable.soNumber ?? '',
  shipText: formatDate(receivable.actualShipmentDate),
  dueText: formatDate(receivable.dueDate),
  flags: receivable.dueStatus ? [receivable.dueStatus] : [],
})

// 應收清單（FIN-01）：沒有新增按鈕，應收由出貨過帳產生。
// 分頁籤分兩組：到期狀態（後端 dueStatus）與應收狀態，一個分頁籤一個條件
export const receivablesList = {
  title: '應收帳款',
  searchPlaceholder: '應收編號、DO、SO 或發票號碼',
  statusMap: 'receivable',
  paged: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1120px',
  // 這頁欄位最多：螢幕窄時右邊少留一點，才不會左右捲動；1700px 以上狀態和其他清單對齊
  actionsSpace: 'clamp(40px, 40px + (100vw - 1440px) * 0.23, 100px)',
  tabs: [
    { label: '全部' },
    // 逾期、即將到期不是應收狀態，筆數顏色直接給，同清單警示欄的顏色
    { label: '逾期', params: { dueStatus: 'OVERDUE' }, groupStart: true, tone: 'danger' },
    { label: '即將到期', params: { dueStatus: 'DUE_SOON' }, tone: 'warning' },
    { label: '待確認', status: 'PENDING_CONFIRMATION', groupStart: true },
    { label: '未收款', status: 'OPEN' },
    { label: '部分收款', status: 'PARTIALLY_PAID' },
    { label: '已結清', status: 'PAID' },
  ],
  // 點欄位標題排序，交給後端
  sortPlacement: 'header',
  sortFields: [
    { key: 'receivableNumber', label: '應收編號' },
    { key: 'dueText', label: '收款期限', apiKey: 'dueDate' },
  ],
  defaultSort: { key: 'dueText', direction: 'asc' }, // 最該收的排最前面
  columns: [
    { key: 'receivableNumber', label: '應收編號', type: 'doc', sub: 'invoiceText', width: '156px' },
    { key: 'customerText', label: '客戶', type: 'text', sub: 'customerCodeText', width: '186px' },
    {
      key: 'doNumber',
      label: 'DO 編號',
      type: 'mono',
      sub: 'soText',
      width: 'calc(112px + clamp(0px, (100vw - 1440px) * 0.09, 24px))',
      grow: false,
    },
    { key: 'shipText', label: '出貨日', type: 'mono', align: 'right', width: '116px' },
    {
      key: 'dueText',
      label: '收款期限',
      type: 'mono',
      align: 'right',
      width: '116px',
      tone: (row) => DUE_TONES[row.dueStatus],
    },
    { key: 'totalAmount', label: '含稅金額', type: 'money', width: '122px' },
    { key: 'balance', label: '未收餘額', type: 'money', width: '122px', grow: false },
    { key: 'flags', label: '警示', type: 'flags', width: '96px' },
    { key: 'status', label: '狀態', type: 'status', width: '96px' },
  ],
  rowLink: (row) => ({ name: 'receivableDetail', params: { id: row.id } }),
}

/**
 * 應收在目前狀態下、目前使用者能做哪些操作（FIN-01，docs/11 §8）。
 * 確認應收：財務，只限待確認；更正發票：財務主管，確認後才有發票可以更正。
 * 登錄收款在收款單頁做，詳情頁不放（使用者決定兩頁功能分開）。
 */
export function receivableActions(receivable, authStore) {
  if (!receivable) return {}
  const pending = receivable.status === 'PENDING_CONFIRMATION'
  const can = (permission) => authStore.hasPermission(permission)
  return {
    confirm: pending && can('RECEIVABLE_CONFIRM'),
    correctInvoice: !pending && can('RECEIVABLE_INVOICE_CORRECT'),
  }
}

/**
 * 詳情頁上方的進度條：出貨過帳 → 確認應收 → 結清，畫法同出貨單。
 * 後端沒有結清時間，只顯示完成。
 */
export function receivableSteps(receivable) {
  const status = receivable.status
  const confirmStep = receivable.confirmation
    ? { state: 'done', time: receivable.confirmation.at }
    : { state: 'current', note: '等待財務確認' }
  const paidStep =
    status === 'PAID'
      ? { state: 'done' }
      : status === 'PENDING_CONFIRMATION'
        ? { state: 'todo' }
        : { state: 'current', note: '全數收款後結清' }
  return [
    { key: 'post', label: '出貨過帳', state: 'done', time: receivable.createdAt },
    { key: 'confirm', label: '確認應收', ...confirmStep },
    { key: 'paid', label: '結清', ...paidStep },
  ]
}
