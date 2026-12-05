// 出貨單的顯示設定：清單設定、可用操作、進度條。回應不含價格；數量是銷售單明細的單位。
import { formatDate } from '@/utils/format'

// 清單用的顯示列
export const toDeliveryOrderRow = (deliveryOrder) => ({
  ...deliveryOrder,
  customerText: deliveryOrder.customerName ?? '—',
  customerCodeText: deliveryOrder.customerCode ?? '',
  plannedText: formatDate(deliveryOrder.plannedShipmentDate),
  actualText: formatDate(deliveryOrder.actualShipmentDate),
  creatorText: deliveryOrder.createdByName ?? '—',
})

// 出貨單清單（WH-03）：搜尋只比對 DO 編號；一個分頁籤一個狀態，分組方式同其他清單。
// 排序交給後端；不能依 SO 編號或客戶排（出貨單只存銷售單 id）
export const deliveryOrdersList = {
  title: '出貨單',
  description:
    '業務從已核准的銷售單通知出貨；倉管揀貨、產生三聯出貨單，交給司機時出貨過帳。不含價格。',
  searchPlaceholder: 'DO 編號',
  statusMap: 'do',
  paged: true,
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動
  modern: true,
  keepPaginationVisible: true,
  minTableWidth: '1120px',
  tabs: [
    { label: '全部' },
    { label: '待揀貨', status: 'DRAFT', groupStart: true },
    { label: '待出貨', status: 'READY' },
    { label: '已出貨', status: 'POSTED', groupStart: true },
    { label: '已作廢', status: 'VOIDED' },
  ],
  sortFields: [
    { label: '預計出貨日', key: 'plannedShipmentDate', asc: '早→晚', desc: '晚→早' },
    { label: 'DO 編號', key: 'doNumber', asc: '舊→新', desc: '新→舊' },
    { label: '實際出貨日', key: 'actualShipmentDate', asc: '早→晚', desc: '晚→早' },
  ],
  defaultSort: { key: 'plannedShipmentDate', direction: 'asc' }, // 最急的排最前面
  columns: [
    { key: 'doNumber', label: 'DO 編號', type: 'doc', width: '160px' },
    { key: 'soNumber', label: 'SO 編號', type: 'mono', width: '150px' },
    { key: 'customerText', label: '客戶', type: 'text', sub: 'customerCodeText', width: '24%' },
    { key: 'plannedText', label: '預計出貨日', type: 'mono', width: '130px' },
    { key: 'actualText', label: '實際出貨日', type: 'mono', width: '130px' },
    { key: 'creatorText', label: '通知人', type: 'text' },
    { key: 'status', label: '狀態', type: 'status', width: '110px' },
  ],
  rowLink: (row) => ({ name: 'deliveryOrderDetail', params: { id: row.id } }),
}

/**
 * 出貨單在目前狀態下、目前使用者能做哪些操作（WH-03，docs/11 §7）。
 * 撤回：通知的業務本人、待揀貨；揀貨、過帳、作廢：倉管；完成揀貨後才有出貨單 PDF。
 */
export function deliveryOrderActions(deliveryOrder, authStore) {
  if (!deliveryOrder) return {}
  const status = deliveryOrder.status
  const can = (permission) => authStore.hasPermission(permission)
  return {
    withdraw:
      status === 'DRAFT' && can('DO_CREATE') && deliveryOrder.createdBy?.id === authStore.user?.id,
    ready: status === 'DRAFT' && can('DO_READY'),
    post: status === 'READY' && can('DO_POST'),
    void: ['DRAFT', 'READY'].includes(status) && can('DO_VOID'),
    document: !!deliveryOrder.ready && can('DO_DOCUMENT_VIEW'),
  }
}

/**
 * 詳情頁上方的進度條：通知出貨 → 完成揀貨 → 出貨過帳，畫法同銷售訂單。
 * state：done 已完成、current 進行中、bad 撤回或作廢、off 不會再走到、todo 還沒到。
 */
export function deliveryOrderSteps(deliveryOrder) {
  const status = deliveryOrder.status
  const voided = status === 'VOIDED'
  const readyStep = deliveryOrder.ready
    ? { state: 'done', time: deliveryOrder.ready.at }
    : voided
      ? { label: '已作廢', state: 'bad', time: deliveryOrder.voidance?.at }
      : { state: 'current', note: '等待倉管揀貨' }
  const postStep = deliveryOrder.posted
    ? { state: 'done', time: deliveryOrder.posted.at }
    : voided
      ? deliveryOrder.ready
        ? { label: '已作廢', state: 'bad', time: deliveryOrder.voidance?.at }
        : { state: 'off' }
      : status === 'READY'
        ? { state: 'current', note: '貨交給司機時過帳' }
        : { state: 'todo' }
  return [
    { key: 'create', label: '通知出貨', state: 'done', time: deliveryOrder.createdAt },
    { key: 'ready', label: '完成揀貨', ...readyStep },
    { key: 'post', label: '出貨過帳', ...postStep },
  ]
}
