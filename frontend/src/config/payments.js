// 收款單（FIN-02）的顯示設定：收款方式中文、清單設定、可用操作。
import { formatDate } from '@/utils/format'

// 收款方式（後端 PaymentMethod）：一張收款單只有一種方式
export const paymentMethodOptions = [
  { value: 'BANK_TRANSFER', label: '匯款' },
  { value: 'CASH', label: '現金' },
  { value: 'CHECK', label: '支票' },
]

export const paymentMethodLabel = (code) =>
  paymentMethodOptions.find((o) => o.value === code)?.label ?? code

// 清單用的顯示列
export const toPaymentRow = (payment) => ({
  ...payment,
  referenceText: payment.referenceNumber ?? '',
  customerText: payment.customerName ?? '—',
  customerCodeText: payment.customerCode ?? '',
  receivedText: formatDate(payment.receivedDate),
  methodText: paymentMethodLabel(payment.method),
})

// 收款單清單（FIN-02）：搜尋比對收款編號與參考號碼；登錄收款按鈕依權限顯示
export const paymentsList = {
  title: '收款單',
  searchPlaceholder: '收款編號或參考號碼',
  primaryAction: '登錄收款',
  statusMap: 'payment',
  paged: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1050px',
  tabs: [
    { label: '全部' },
    { label: '已確認', status: 'CONFIRMED', groupStart: true },
    { label: '已作廢', status: 'VOIDED' },
  ],
  // 點欄位標題排序，交給後端；只開放編號與日期
  sortPlacement: 'header',
  sortFields: [
    { key: 'paymentNumber', label: '收款編號' },
    { key: 'receivedText', label: '收款日', apiKey: 'receivedDate' },
  ],
  defaultSort: { key: 'receivedText', direction: 'desc' },
  columns: [
    { key: 'paymentNumber', label: '收款編號', type: 'doc', sub: 'referenceText', width: '156px' },
    { key: 'customerText', label: '客戶', type: 'text', sub: 'customerCodeText', width: '250px' },
    { key: 'receivedText', label: '收款日', type: 'mono', align: 'right', width: '126px' },
    { key: 'methodText', label: '收款方式', type: 'text', align: 'right', width: '104px' },
    { key: 'amount', label: '金額', type: 'money', width: '136px' },
    { key: 'status', label: '狀態', type: 'status', width: '100px' },
  ],
  rowLink: (row) => ({ name: 'paymentDetail', params: { id: row.id } }),
}

// 收款單能做的操作：作廢只限財務主管、已確認的收款單（docs/11 §8）
export function paymentActions(payment, authStore) {
  if (!payment) return {}
  return {
    void: payment.status === 'CONFIRMED' && authStore.hasPermission('PAYMENT_VOID'),
  }
}
