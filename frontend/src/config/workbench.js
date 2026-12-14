// 我的工作台（HOME-01）的顯示設定：區塊、各角色的資料來源、日曆用的日期工具。
// 後端沒有工作台專用的 API，依 12 號文件 §HOME-01 組合「我的待核准」與各模組既有的查詢，所有分頁都抓完。
// 還沒完成的事都是待辦事項，用狀態標籤分開（待核准、待修正、草稿、送審中、待交貨……）。
// 逾期盡量用後端的判斷：應收用 dueStatus，訂單交期用未出貨明細的 overdue；
// 採購單、出貨單後端沒有給，才用日期和今天比。
// 看的範圍照後端：清單給什麼就列什麼，前端不另外篩「自己的」（業務的未出貨明細由後端只給自己負責的）。
import { fetchAnalytics, fetchAnalyticsSources } from '@/api/analytics'
import { fetchMyPendingApprovals } from '@/api/approvals'
import { fetchCompanyItems } from '@/api/companyItems'
import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import { fetchCustomerPrices } from '@/api/customerPrices'
import { fetchCustomers } from '@/api/customers'
import { fetchDeliveryOrders } from '@/api/deliveryOrders'
import { fetchGoodsReceipts, fetchOpenPurchaseOrders } from '@/api/goodsReceipts'
import { fetchPurchaseOrders } from '@/api/purchaseOrders'
import { fetchReceivables } from '@/api/receivables'
import { fetchSalesOrders } from '@/api/salesOrders'
import { fetchStandardPrices } from '@/api/standardPrices'
import { fetchSuppliers } from '@/api/suppliers'
import { SHORTAGE_SUPPLY_STATUSES, SUPPLY_LABELS } from '@/config/analytics'
import { targetTypeLabel } from '@/config/approvals'
import { statusOf } from '@/config/status'
import { formatDate, formatMoney } from '@/utils/format'

// 待辦事項的狀態標籤，依處理順序排；這個角色有對應資料來源的標籤都顯示，0 筆也顯示
export const WORK_TABS = [
  { id: 'approvals', label: '待核准' },
  { id: 'returned', label: '待修正' },
  { id: 'draft', label: '草稿' },
  { id: 'submitted', label: '送審中' },
  { id: 'planning', label: '待採購' },
  { id: 'delivery', label: '待交貨' },
  { id: 'arrival', label: '採購在途' },
  { id: 'receiving', label: '待收貨' },
  { id: 'picking', label: '待揀貨' },
  { id: 'shipping', label: '待出貨' },
  { id: 'confirming', label: '待確認' },
  { id: 'collection', label: '待收款' },
]

// 放進右側「近期事項」的日期種類（待採購雖然帶著交期，但同一行已經在待交貨，不重複放）
const EVENT_KINDS = ['交期', '到貨', '出貨', '收款期限']
// 近期事項列今天起幾天內的事件（同倉管原本「近期到貨與出貨」的範圍，也同後端應收「7 天內到期」）
export const UPCOMING_DAYS = 7

// 後端每頁最多 100 筆（max-page-size），一頁一頁抓到最後一頁
const PAGE_SIZE = 100
async function readAll(fetchPage, params = {}) {
  const rows = []
  for (let page = 0; ; page += 1) {
    const result = await fetchPage({ ...params, page, size: PAGE_SIZE })
    rows.push(...result.content)
    if (page + 1 >= result.totalPages) return rows
  }
}

const doc = (name, id) => ({ name, params: { id } })
// 應收列共用的欄位：給右側「近期收款期限」用（到期狀態由後端判斷，金額是後端給的未收餘額，TWD 整數）
const DUE_TAGS = { OVERDUE: ['逾期', 'bad'], DUE_SOON: ['即將到期', 'warn'] }
const receivableExtras = (r) => ({
  dueStatus: r.dueStatus,
  kindLabel: DUE_TAGS[r.dueStatus]?.[0],
  kindTone: DUE_TAGS[r.dueStatus]?.[1],
  stateLabel: statusOf('receivable', r.status).label,
  amountText: `未收 ${formatMoney(r.balance, 0)}`,
})
const day = (instant) => formatDate(instant)

// 需要送審的資料；edit 是能修改這類資料的權限，type 對到待核准的 targetType
const REVIEWABLE = [
  {
    type: 'CUSTOMER',
    edit: 'CUSTOMER_UPDATE',
    statuses: ['RETURNED', 'DRAFT', 'PENDING_APPROVAL'],
    statusMap: 'master',
    fetch: fetchCustomers,
    toRow: (c) => ({ code: c.customerCode, party: c.name, date: day(c.createdAt) }),
    to: (c) => doc('customerDetail', c.id),
  },
  {
    type: 'CUSTOMER_ITEM_MAPPING',
    edit: 'CUSTOMER_ITEM_MAPPING_UPDATE',
    statuses: ['RETURNED', 'DRAFT', 'PENDING_APPROVAL'],
    statusMap: 'master',
    fetch: fetchCustomerItemMappings,
    toRow: (m) => ({ code: m.customerItemCode, party: m.customer?.name, date: day(m.createdAt) }),
    to: (m) => doc('customerItemMappingDetail', m.id),
  },
  {
    type: 'CUSTOMER_PRICE',
    edit: 'CUSTOMER_PRICE_CREATE',
    statuses: ['REJECTED', 'PENDING_REVIEW'],
    statusMap: 'price',
    fetch: fetchCustomerPrices,
    toRow: (p) => ({ code: p.customerItemCode, party: p.customerCode, date: day(p.createdAt) }),
    to: (p) => doc('customerItemMappingDetail', p.customerItemMappingId),
  },
  {
    type: 'STANDARD_PRICE',
    edit: 'STANDARD_PRICE_CREATE',
    statuses: ['REJECTED', 'PENDING_REVIEW'],
    statusMap: 'price',
    fetch: fetchStandardPrices,
    toRow: (p) => ({ code: p.itemCode, party: p.itemName, date: day(p.createdAt) }),
    to: (p) => doc('companyItemDetail', p.companyItemId),
  },
  {
    type: 'SALES_ORDER',
    edit: 'SO_UPDATE',
    statuses: ['RETURNED', 'DRAFT', 'PENDING_APPROVAL'],
    statusMap: 'so',
    fetch: fetchSalesOrders,
    toRow: (so) => ({ code: so.soNumber, party: so.customerName, date: day(so.createdAt) }),
    to: (so) => doc('salesOrderDetail', so.id),
  },
  {
    type: 'SUPPLIER',
    edit: 'SUPPLIER_UPDATE',
    statuses: ['RETURNED', 'DRAFT', 'PENDING_APPROVAL'],
    statusMap: 'master',
    fetch: fetchSuppliers,
    toRow: (s) => ({ code: s.supplierCode, party: s.name, date: day(s.createdAt) }),
    to: (s) => doc('supplierDetail', s.id),
  },
  {
    type: 'COMPANY_ITEM',
    edit: 'COMPANY_ITEM_UPDATE',
    statuses: ['RETURNED', 'DRAFT', 'PENDING_APPROVAL'],
    statusMap: 'master',
    fetch: fetchCompanyItems,
    toRow: (i) => ({ code: i.itemCode, party: i.name, date: null }),
    to: (i) => doc('companyItemDetail', i.id),
  },
  {
    type: 'PURCHASE_ORDER',
    edit: 'PO_UPDATE',
    statuses: ['RETURNED', 'DRAFT', 'PENDING_APPROVAL'],
    statusMap: 'po',
    fetch: fetchPurchaseOrders,
    toRow: (po) => ({ code: po.poNumber, party: po.supplierName, date: day(po.createdAt) }),
    to: (po) => doc('purchaseOrderDetail', po.id),
  },
]

// 送審資料的狀態對到哪個標籤，以及列標題「資料類型＋這一項」的後半
const REVIEW_PLACES = {
  RETURNED: ['returned', '修正'],
  REJECTED: ['returned', '重新申請'],
  DRAFT: ['draft', '送審'],
  PENDING_APPROVAL: ['submitted', '審核進度'],
  PENDING_REVIEW: ['submitted', '覆核進度'],
}

/**
 * 依目前使用者的權限決定要查哪些資料。每個來源：tab 放進哪個標籤、load 抓資料，
 * toRows 把一筆轉成工作台的列（可以是多列）。
 * 一列的欄位：tab 放在哪個標籤、title 要做什麼、type 資料類型、code 單號、party 對象、status 狀態文字、
 * date 與 dateKind、overdue 是否逾期、target 對到待核准、to 點了去哪裡。
 */
export function workbenchSources(can, canApprove) {
  const sources = []

  if (canApprove) {
    sources.push({
      key: 'approvals',
      label: '待核准',
      tab: 'approvals',
      load: () => readAll(fetchMyPendingApprovals),
      toRows: (a) => [
        {
          tab: 'approvals',
          title: `${targetTypeLabel(a.targetType)}核准`,
          code: a.targetLabel,
          party: a.submitter?.name,
          status: '待核准',
          date: day(a.submittedAt),
          dateKind: '送審',
          to: { name: 'approvalTarget', params: { type: a.targetType, id: a.targetId } },
        },
      ],
    })
  }

  for (const item of REVIEWABLE.filter((r) => can(r.edit))) {
    const typeLabel = targetTypeLabel(item.type)
    for (const status of item.statuses) {
      const [tab, action] = REVIEW_PLACES[status]
      sources.push({
        key: `${item.type}-${status}`,
        tab,
        label: typeLabel,
        load: () => readAll(item.fetch, { status }),
        toRows: (d) => [
          {
            tab,
            type: typeLabel,
            title: `${typeLabel}${action}`,
            status: statusOf(item.statusMap, d.status).label,
            dateKind: '建立',
            target: `${item.type}:${d.id}`,
            to: item.to(d),
            ...item.toRow(d),
          },
        ],
      })
    }
  }

  // 業務：還沒出完的訂單明細（未出貨明細 API；後端只給業務自己負責的，主管看全部）。
  // 交期早於今天由後端判斷（overdue）
  if (can('SO_CREATE') && (can('ANALYTICS_SALES_VIEW') || can('ANALYTICS_SALES_VIEW_ALL'))) {
    sources.push({
      key: 'so-lines',
      label: '訂單交期',
      tab: 'delivery',
      load: () => readAll((p) => fetchAnalyticsSources('backlog', p)),
      toRows: (line) => [
        {
          key: `so-line:${line.salesOrderLineId}`,
          tab: 'delivery',
          title: line.overdue ? '訂單逾期未交' : '訂單交期追蹤',
          type: '銷售訂單',
          code: `${line.soNumber} #${line.lineNo}`,
          party: line.customerName,
          status: SUPPLY_LABELS[line.supplyStatus] ?? line.supplyStatus,
          shortage: SHORTAGE_SUPPLY_STATUSES.includes(line.supplyStatus),
          date: line.deliveryDate,
          dateKind: '交期',
          overdue: line.overdue,
          to: doc('salesOrderDetail', line.salesOrderId),
        },
      ],
    })
  }

  // 採購：缺貨分析裡受影響、還有尚待規劃數量的訂單明細（數量由後端計算）
  if (can('PO_CREATE') && can('ANALYTICS_SHORTAGE_VIEW')) {
    sources.push({
      key: 'planning',
      label: '待採購需求',
      tab: 'planning',
      load: async () => {
        const data = await fetchAnalytics('shortage')
        const lines = new Map()
        for (const risk of data.items ?? []) {
          for (const line of risk.affectedLines ?? []) {
            if (Number(line.unplannedQty) > 0) {
              lines.set(line.salesOrderLineId, { ...line, itemCode: risk.itemCode })
            }
          }
        }
        return [...lines.values()]
      },
      toRows: (line) => [
        {
          key: `plan:${line.salesOrderLineId}`,
          tab: 'planning',
          title: `採購安排：${line.itemCode}`,
          type: '銷售訂單',
          code: `${line.soNumber} #${line.lineNo}`,
          party: line.customerName,
          status: '待採購',
          shortage: true,
          date: line.deliveryDate,
          dateKind: '交期',
          to: doc('salesOrderDetail', line.salesOrderId),
        },
      ],
    })
  }

  // 採購（不能收貨的人）：已下單的採購單看預計到貨日，已過的標逾期（後端沒有給判斷，用日期和今天比）
  if (can('PO_CREATE') && !can('GOODS_RECEIPT_POST')) {
    for (const status of ['APPROVED', 'PARTIALLY_RECEIVED']) {
      sources.push({
        key: `po-${status}`,
        label: '採購到貨',
        tab: 'arrival',
        load: () => readAll(fetchPurchaseOrders, { status }),
        toRows: (po) => [
          {
            tab: 'arrival',
            pastDue: po.expectedArrivalDate,
            title: '採購到貨追蹤',
            type: '採購單',
            code: po.poNumber,
            party: po.supplierName,
            status: statusOf('po', po.status).label,
            date: po.expectedArrivalDate,
            dateKind: '到貨',
            to: doc('purchaseOrderDetail', po.id),
          },
        ],
      })
    }
  }

  // 倉管：待收貨、待揀貨、待出貨；日期已過的標逾期（後端沒有給判斷，用日期和今天比）
  if (can('GOODS_RECEIPT_POST')) {
    sources.push({
      key: 'receiving',
      label: '待收貨',
      tab: 'receiving',
      load: () => readAll(fetchOpenPurchaseOrders),
      toRows: (po) => [
        {
          tab: 'receiving',
          pastDue: po.expectedArrivalDate,
          title: '收貨入庫',
          type: '採購單',
          code: po.poNumber,
          party: po.supplierName,
          status: statusOf('po', po.status).label,
          date: po.expectedArrivalDate,
          dateKind: '到貨',
          to: { name: 'receiving' },
        },
      ],
    })
  }
  for (const [status, permission, tab, title] of [
    ['DRAFT', 'DO_READY', 'picking', '揀貨備貨'],
    ['READY', 'DO_POST', 'shipping', '出貨過帳'],
  ]) {
    if (!can(permission)) continue
    sources.push({
      key: `do-${status}`,
      label: '出貨單',
      tab,
      load: () => readAll(fetchDeliveryOrders, { status }),
      toRows: (d) => [
        {
          tab,
          pastDue: d.plannedShipmentDate,
          title,
          type: '出貨單',
          code: d.doNumber,
          party: d.customerName,
          status: statusOf('do', d.status).label,
          date: d.plannedShipmentDate,
          dateKind: '出貨',
          to: doc('deliveryOrderDetail', d.id),
        },
      ],
    })
  }

  // 財務：待確認的應收、未收清的應收；逾期與 7 天內到期依後端的 dueStatus
  if (can('RECEIVABLE_CONFIRM')) {
    sources.push({
      key: 'receivable-pending',
      label: '應收待確認',
      tab: 'confirming',
      load: () => readAll(fetchReceivables, { status: 'PENDING_CONFIRMATION' }),
      toRows: (r) => [
        {
          tab: 'confirming',
          title: '應收帳款確認',
          type: '應收',
          code: r.receivableNumber,
          party: r.customerName,
          status: statusOf('receivable', r.status).label,
          date: r.dueDate,
          dateKind: '收款期限',
          overdue: r.dueStatus === 'OVERDUE',
          to: doc('receivableDetail', r.id),
          ...receivableExtras(r),
        },
      ],
    })
  }
  if (can('PAYMENT_CONFIRM')) {
    for (const status of ['OPEN', 'PARTIALLY_PAID']) {
      sources.push({
        key: `receivable-${status}`,
        label: '應收追蹤',
        tab: 'collection',
        load: () => readAll(fetchReceivables, { status }),
        toRows: (r) => [
          {
            tab: 'collection',
            title: r.dueStatus === 'OVERDUE' ? '逾期帳款催收' : '收款追蹤',
            type: '應收',
            code: r.receivableNumber,
            party: r.customerName,
            status:
              r.dueStatus === 'DUE_SOON' ? '即將到期' : statusOf('receivable', r.status).label,
            date: r.dueDate,
            dateKind: '收款期限',
            overdue: r.dueStatus === 'OVERDUE',
            to: doc('receivableDetail', r.id),
            ...receivableExtras(r),
          },
        ],
      })
    }
  }
  return sources
}

/**
 * 右邊「追蹤事項」裡依角色的清單：業務看自己的訂單追蹤，採購看最近的收貨紀錄。
 * 倉管的到貨與出貨、財務的收款期限由「近期事項」涵蓋，不另外列。
 */
export function workbenchPanels(can) {
  const panels = []
  // 業務：訂單進度（簡易追蹤）。依未出貨明細把還沒出完的訂單分組，
  // 出貨狀態看這張訂單有哪些出貨單，供應狀態顯示最需要注意的那一個；都不算數量
  if (can('DO_CREATE') && (can('ANALYTICS_SALES_VIEW') || can('ANALYTICS_SALES_VIEW_ALL'))) {
    panels.push({
      key: 'my-orders',
      title: '訂單進度',
      icon: 'doc',
      note: '尚未全數出貨的銷售訂單',
      orders: true,
      load: async () => [
        ...(await readAll(fetchDeliveryOrders, { status: 'DRAFT' })),
        ...(await readAll(fetchDeliveryOrders, { status: 'READY' })),
        ...(await readAll(fetchDeliveryOrders, { status: 'POSTED' })),
      ],
    })
  }
  if (can('PO_CREATE') && can('GOODS_RECEIPT_VIEW') && !can('GOODS_RECEIPT_POST')) {
    panels.push({
      key: 'recent-receipts',
      title: '近期收貨',
      icon: 'inbound',
      note: '近期已過帳的收貨單',
      load: async () => (await fetchGoodsReceipts({ page: 0, size: 10 })).content,
      toRow: (g) => ({
        key: `receipt:${g.id}`,
        code: g.receiptNumber,
        party: `${g.supplierName}・${g.poNumber}`,
        status: '已收貨',
        date: g.receivedDate,
        dateKind: '收貨',
        to: doc('goodsReceiptDetail', g.id),
      }),
    })
  }
  return panels
}

// 逾期的排最前面，其次依日期由早到晚，沒有日期的放最後
const byUrgency = (a, b) =>
  Number(Boolean(b.overdue)) - Number(Boolean(a.overdue)) ||
  (a.date || '9999').localeCompare(b.date || '9999') ||
  String(a.code).localeCompare(String(b.code))

// 一張訂單有好幾行時，顯示最需要注意的供應狀態（由前往後越需要注意）
const SUPPLY_ORDER = [
  'UNPLANNED',
  'PURCHASE_DELAY_RISK',
  'PLANNED_NOT_ORDERED',
  'PARTIALLY_RECEIVED',
  'IN_TRANSIT',
  'READY',
]
const SUPPLY_TONES = { UNPLANNED: 'bad', PURCHASE_DELAY_RISK: 'bad', READY: 'good' }

// 訂單進度：未出貨明細依訂單分組；出貨狀態看有沒有已出貨、待揀貨或待出貨的出貨單
function myOrders(lines, deliveryOrders) {
  const orders = new Map()
  for (const line of lines) {
    const order = orders.get(line.salesOrderId) ?? {
      key: `order:${line.salesOrderId}`,
      code: line.soNumber,
      party: line.customerName,
      date: null,
      dateKind: '交期',
      overdue: false,
      supplyRank: SUPPLY_ORDER.length,
      to: doc('salesOrderDetail', line.salesOrderId),
    }
    if (line.deliveryDate && (!order.date || line.deliveryDate < order.date)) {
      order.date = line.deliveryDate
    }
    order.overdue ||= line.overdue
    const rank = SUPPLY_ORDER.indexOf(line.supplyStatus)
    if (rank >= 0 && rank < order.supplyRank) order.supplyRank = rank
    orders.set(line.salesOrderId, order)
  }
  const shipped = new Set()
  const notified = new Set()
  for (const d of deliveryOrders) {
    if (d.status === 'POSTED') shipped.add(d.salesOrderId)
    else notified.add(d.salesOrderId)
  }
  return [...orders.entries()]
    .map(([id, order]) => {
      const supply = SUPPLY_ORDER[order.supplyRank]
      return {
        ...order,
        status: shipped.has(id) ? '部分出貨' : notified.has(id) ? '已通知出貨' : '未出貨',
        supply: SUPPLY_LABELS[supply] ?? '',
        supplyTone: SUPPLY_TONES[supply] ?? '',
      }
    })
    .sort(
      (a, b) =>
        Number(b.overdue) - Number(a.overdue) ||
        Number(b.supplyTone === 'bad') - Number(a.supplyTone === 'bad') ||
        (a.date || '9999').localeCompare(b.date || '9999'),
    )
}

/**
 * 把各來源組成待辦事項的標籤、日曆事件與右邊的近期清單。results：{ [來源 key]: 資料陣列 }。
 * 已經在我的待核准裡的，不再放進送審中。
 */
export function buildWorkbench(sources, panels, results, today) {
  const rows = sources.flatMap((source) =>
    (results[source.key] ?? []).flatMap((item, i) =>
      source.toRows(item).map((row) => ({ key: `${source.key}:${item.id ?? i}`, ...row })),
    ),
  )
  for (const row of rows) {
    // 採購單、收貨、出貨單：日期已過就標逾期（後端沒有給判斷）
    if (row.pastDue !== undefined) row.overdue = Boolean(row.pastDue && row.pastDue < today)
    if (row.overdue) row.status = '已逾期'
  }

  const pendingTargets = new Set(
    (results.approvals ?? []).map((a) => `${a.targetType}:${a.targetId}`),
  )
  const visible = rows.filter(
    (r) => !(r.tab === 'submitted' && r.target && pendingTargets.has(r.target)),
  )
  // 這個角色會有的標籤（有對應的資料來源）都列出來，沒有資料時顯示 0
  const roleTabs = new Set(sources.map((source) => source.tab))
  const tabs = WORK_TABS.filter((tab) => roleTabs.has(tab.id)).map((tab) => ({
    ...tab,
    rows: visible.filter((r) => r.tab === tab.id).sort(byUrgency),
  }))

  const events = visible
    .filter((r) => r.tab !== 'planning' && EVENT_KINDS.includes(r.dateKind) && r.date)
    .sort((a, b) => a.date.localeCompare(b.date) || String(a.code).localeCompare(String(b.code)))
  // 近期事項：今天到第 7 天（含頭尾，同後端應收的 DUE_SOON）、還沒逾期的事件；逾期的已經在左邊待辦事項標紅
  const upcomingEnd = addDays(today, UPCOMING_DAYS)
  const upcoming = events.filter((e) => !e.overdue && e.date >= today && e.date <= upcomingEnd)

  const weekLater = addDays(today, 7)
  const panelLists = panels.map((panel) => ({
    ...panel,
    rows: panel.orders
      ? myOrders(results['so-lines'] ?? [], results[panel.key] ?? [])
      : panel.fromTabs
        ? visible
            .filter((r) => panel.fromTabs.includes(r.tab) && r.date)
            .filter(panel.pick ?? ((r) => r.overdue || r.date <= weekLater))
            .sort(
              (a, b) =>
                a.date.localeCompare(b.date) || String(a.code).localeCompare(String(b.code)),
            )
        : (results[panel.key] ?? [])
            .map(panel.toRow)
            .sort((a, b) =>
              panel.key === 'recent-receipts'
                ? (b.date || '').localeCompare(a.date || '')
                : (a.date || '9999').localeCompare(b.date || '9999'),
            ),
  }))
  return { tabs, events, upcoming, panels: panelLists }
}

// ---- 日期工具（YYYY-MM-DD 字串，以 UTC 計算避免時區位移）：近期事項、列的日期顯示用 ----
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

// 「12 月 4 日（四）」
export function dateLabel(value) {
  const date = dateValue(value)
  return date
    ? `${date.getUTCMonth() + 1} 月 ${date.getUTCDate()} 日（${'日一二三四五六'[date.getUTCDay()]}）`
    : '未排定日期'
}
