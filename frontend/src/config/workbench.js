// 我的工作台（HOME-01）的顯示設定：工作區塊、資料來源、日曆用的日期工具。
// 後端沒有工作台專用的 API，依 12 號文件 §HOME-01 組合「我的待核准」與各模組既有的清單查詢。
// 每個來源只查第一頁（後端篩選與排序），區塊底部連到完整清單；數量用後端回傳的總筆數。
import { fetchMyPendingApprovals } from '@/api/approvals'
import { fetchDeliveryOrders } from '@/api/deliveryOrders'
import { fetchOpenPurchaseOrders } from '@/api/goodsReceipts'
import { fetchPurchaseOrders } from '@/api/purchaseOrders'
import { fetchReceivables } from '@/api/receivables'
import { fetchSalesOrders } from '@/api/salesOrders'
import { targetTypeLabel } from '@/config/approvals'
import { statusOf } from '@/config/status'
import { formatDate } from '@/utils/format'

const PAGE = { page: 0, size: 20 }

// 工作區塊，依顯示順序；沒有資料的區塊不顯示
export const WORK_SECTIONS = [
  { id: 'approvals', title: '待核准', icon: 'check', to: { name: 'approvals' } },
  { id: 'tasks', title: '待辦事項', icon: 'list' },
  { id: 'tracking', title: '追蹤事項', icon: 'clock' },
  { id: 'receiving', title: '待收貨', icon: 'box', to: { name: 'receiving' } },
  { id: 'shipping', title: '出貨作業', icon: 'truck', to: { name: 'deliveryOrders' } },
  { id: 'receivables', title: '應收追蹤', icon: 'coin', to: { name: 'receivables' } },
]

const doc = (name, id) => ({ name, params: { id } })

/**
 * 依目前使用者的權限決定要查哪些清單。
 * 每個來源：section 放在哪個區塊、load 查第一頁、toRow 把一筆資料轉成工作台的一列。
 * 一列的欄位：title 要做什麼、code 單號、party 客戶或供應商、status 狀態文字、
 * date 與 dateKind（日期與它代表什麼）、event 是否放進日曆、overdue 是否逾期、to 點了去哪裡。
 */
export function workbenchSources(can, canApprove) {
  const sources = []
  if (canApprove) {
    sources.push({
      key: 'approvals',
      label: '待核准',
      section: 'approvals',
      load: () => fetchMyPendingApprovals(PAGE),
      toRow: (a) => ({
        title: `審核${targetTypeLabel(a.targetType)}`,
        code: a.targetLabel,
        party: a.submitter?.name,
        status: '待審核',
        date: formatDate(a.submittedAt),
        dateKind: '送審',
        to: { name: 'approvalTarget', params: { type: a.targetType, id: a.targetId } },
      }),
    })
  }
  if (can('SO_UPDATE')) {
    for (const status of ['RETURNED', 'DRAFT']) {
      sources.push({
        key: `so-${status}`,
        label: '銷售訂單待辦',
        section: 'tasks',
        to: { name: 'salesOrders' },
        load: () => fetchSalesOrders({ ...PAGE, status }),
        toRow: (so) => ({
          title: status === 'RETURNED' ? '修正退回的銷售訂單' : '完成未送審的銷售訂單',
          code: so.soNumber,
          party: so.customerName,
          status: statusOf('so', so.status).label,
          date: formatDate(so.createdAt),
          dateKind: '建立',
          to: doc('salesOrderDetail', so.id),
        }),
      })
    }
  }
  if (can('PO_UPDATE')) {
    for (const status of ['RETURNED', 'DRAFT']) {
      sources.push({
        key: `po-${status}`,
        label: '採購單待辦',
        section: 'tasks',
        to: { name: 'purchaseOrders' },
        load: () => fetchPurchaseOrders({ ...PAGE, status }),
        toRow: (po) => ({
          title: status === 'RETURNED' ? '修正退回的採購單' : '完成未送審的採購單',
          code: po.poNumber,
          party: po.supplierName,
          status: statusOf('po', po.status).label,
          date: formatDate(po.createdAt),
          dateKind: '建立',
          to: doc('purchaseOrderDetail', po.id),
        }),
      })
    }
  }
  if (can('SO_VIEW')) {
    // 清單不能依交期排序，改用訂單日期由舊到新：較早的訂單通常交期也較早
    sources.push({
      key: 'so-approved',
      label: '銷售訂單交期',
      section: 'tracking',
      to: { name: 'salesOrders' },
      load: () => fetchSalesOrders({ ...PAGE, status: 'APPROVED', sort: 'orderDate,asc' }),
      toRow: (so) => ({
        title: '追蹤銷售訂單交期',
        code: so.soNumber,
        party: so.customerName,
        status: '待交貨',
        date: so.earliestDeliveryDate,
        dateKind: '交期',
        event: '交期',
        to: doc('salesOrderDetail', so.id),
      }),
    })
  }
  // 有收貨權限的人在「待收貨」看到同一批採購單，這裡就不重複列
  if (can('PO_VIEW') && !can('GOODS_RECEIPT_VIEW')) {
    for (const status of ['APPROVED', 'PARTIALLY_RECEIVED']) {
      sources.push({
        key: `po-${status}`,
        label: '採購到貨',
        section: 'tracking',
        to: { name: 'purchaseOrders' },
        load: () => fetchPurchaseOrders({ ...PAGE, status, sort: 'expectedArrivalDate,asc' }),
        toRow: (po) => ({
          title: '追蹤採購到貨',
          code: po.poNumber,
          party: po.supplierName,
          status: statusOf('po', po.status).label,
          date: po.expectedArrivalDate,
          dateKind: '到貨',
          event: '到貨',
          to: doc('purchaseOrderDetail', po.id),
        }),
      })
    }
  }
  if (can('GOODS_RECEIPT_VIEW')) {
    sources.push({
      key: 'receiving',
      label: '待收貨',
      section: 'receiving',
      load: () => fetchOpenPurchaseOrders(PAGE),
      toRow: (po) => ({
        title: '核對待收貨品項',
        code: po.poNumber,
        party: po.supplierName,
        status: statusOf('po', po.status).label,
        date: po.expectedArrivalDate,
        dateKind: '到貨',
        event: '到貨',
        to: { name: 'receiving' },
      }),
    })
  }
  if (can('DO_VIEW')) {
    for (const status of ['READY', 'DRAFT']) {
      sources.push({
        key: `do-${status}`,
        label: '出貨作業',
        section: 'shipping',
        load: () => fetchDeliveryOrders({ ...PAGE, status, sort: 'plannedShipmentDate,asc' }),
        toRow: (d) => ({
          title: status === 'READY' ? '核對待出貨的出貨單' : '確認揀貨準備',
          code: d.doNumber,
          party: d.customerName,
          status: statusOf('do', d.status).label,
          date: d.plannedShipmentDate,
          dateKind: '出貨',
          event: '出貨',
          to: doc('deliveryOrderDetail', d.id),
        }),
      })
    }
  }
  if (can('RECEIVABLE_VIEW')) {
    sources.push({
      key: 'receivable-pending',
      label: '應收待確認',
      section: 'receivables',
      load: () => fetchReceivables({ ...PAGE, status: 'PENDING_CONFIRMATION' }),
      toRow: (r) => ({
        title: '確認出貨產生的應收帳款',
        code: r.receivableNumber,
        party: r.customerName,
        status: statusOf('receivable', r.status).label,
        date: formatDate(r.createdAt),
        dateKind: '建立',
        to: doc('receivableDetail', r.id),
      }),
    })
    for (const status of ['OPEN', 'PARTIALLY_PAID']) {
      sources.push({
        key: `receivable-${status}`,
        label: '應收追蹤',
        section: 'receivables',
        load: () => fetchReceivables({ ...PAGE, status }),
        // 逾期由後端依今天判斷（dueStatus），前端不自己算
        toRow: (r) => ({
          title: '追蹤尚未收清的款項',
          code: r.receivableNumber,
          party: r.customerName,
          status: r.dueStatus === 'OVERDUE' ? '已逾期' : statusOf('receivable', r.status).label,
          date: r.dueDate,
          dateKind: '到期',
          event: '應收',
          overdue: r.dueStatus === 'OVERDUE',
          to: doc('receivableDetail', r.id),
        }),
      })
    }
  }
  return sources
}

/**
 * 把各來源的第一頁組成區塊與日曆事件。
 * results：{ [來源 key]: PageResponse }。交期、到貨、出貨日早於今天的標成逾期（應收用後端的 dueStatus）。
 */
export function buildWorkbench(sources, results, today) {
  const sections = WORK_SECTIONS.map((section) => {
    const own = sources.filter((s) => s.section === section.id && results[s.key])
    const rows = own.flatMap((s) =>
      results[s.key].content.map((item) => {
        const row = { key: `${s.key}:${item.id}`, ...s.toRow(item) }
        if (row.event && row.overdue === undefined)
          row.overdue = Boolean(row.date && row.date < today)
        if (row.overdue && row.status !== '已逾期') row.status = '已逾期'
        return row
      }),
    )
    const total = own.reduce((sum, s) => sum + (results[s.key].totalElements ?? 0), 0)
    const to = section.to ?? own[0]?.to
    return { ...section, rows, total, to }
  }).filter((section) => section.rows.length)
  const events = sections
    .flatMap((section) => section.rows)
    .filter((row) => row.event && row.date)
    .sort((a, b) => a.date.localeCompare(b.date) || String(a.code).localeCompare(String(b.code)))
  return { sections, events }
}

// ---- 日曆用的日期工具（YYYY-MM-DD 字串，以 UTC 計算避免時區位移） ----
export function dateValue(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null
  const date = new Date(`${value}T00:00:00Z`)
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value ? date : null
}

export function addDays(value, amount) {
  const date = dateValue(value)
  if (!date) return null
  date.setUTCDate(date.getUTCDate() + amount)
  return date.toISOString().slice(0, 10)
}

// 一個月的日曆格子，週一開始，前後補滿整週
export function monthDates(month) {
  const first = dateValue(`${month}-01`)
  if (!first) return []
  const offset = (first.getUTCDay() + 6) % 7
  const last = new Date(first)
  last.setUTCMonth(last.getUTCMonth() + 1, 0)
  return Array.from({ length: Math.ceil((offset + last.getUTCDate()) / 7) * 7 }, (_, i) =>
    addDays(`${month}-01`, i - offset),
  )
}

export function shiftMonth(month, offset) {
  const date = dateValue(`${month}-01`)
  if (!date) return null
  date.setUTCMonth(date.getUTCMonth() + offset)
  return date.toISOString().slice(0, 7)
}

// 「12 月 4 日（四）」
export function dateLabel(value) {
  const date = dateValue(value)
  return date
    ? `${date.getUTCMonth() + 1} 月 ${date.getUTCDate()} 日（${'日一二三四五六'[date.getUTCDay()]}）`
    : '未排定日期'
}
