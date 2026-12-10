import {
  ANALYTICS_TABS,
  RECEIVABLE_PERMISSIONS,
  SALES_PERMISSIONS,
  SHORTAGE_PERMISSIONS,
  SUMMARY_SOURCE_LINKS,
} from './analytics'

// 營運助理（AI-02）畫面用的設定：查詢主題，以及參考資料怎麼連回系統。
// 問題的內容由使用者決定；回答、來源與建議追問都來自後端。

export const QUESTION_MAX_LENGTH = 500

// 查詢主題：依後端能查的資料分類（07 號文件「營運助理」的查詢項目），點了直接以主題名稱提問
// tone：圖示的顏色，每個主題一種，方便辨認；紅色留給逾期，不使用
// permissions：查這個主題要用到的分析權限，後端每個分析各自檢查，沒有權限就查不到，所以不顯示
export const ASSISTANT_TOPICS = [
  {
    id: 'sales',
    title: '營收與接單',
    desc: '營收、接單與前期比較',
    icon: 'chart',
    tone: 'brown',
    permissions: SALES_PERMISSIONS,
  },
  {
    id: 'backlog',
    title: '訂單與交貨',
    desc: '未出貨訂單與交期',
    icon: 'truck',
    tone: 'green',
    permissions: SALES_PERMISSIONS,
  },
  {
    id: 'shortage',
    title: '缺貨與採購',
    desc: '缺貨風險與採購進度',
    icon: 'box',
    tone: 'orange',
    permissions: SHORTAGE_PERMISSIONS,
  },
  {
    id: 'receivable',
    title: '應收帳款',
    desc: '未收款項與逾期',
    icon: 'wallet',
    tone: 'purple',
    permissions: RECEIVABLE_PERMISSIONS,
  },
  {
    id: 'customers',
    title: '客戶近況',
    desc: '交易變化與往來情形',
    icon: 'user',
    tone: 'pink',
    permissions: SALES_PERMISSIONS, // 交易降溫，後端用業績分析的權限
  },
]

// 目前使用者看得到的查詢主題
export const availableAssistantTopics = (hasPermission) =>
  ASSISTANT_TOPICS.filter((t) => t.permissions.some(hasPermission))

// 每一輪後端記錄的查詢項目（toolCalls 的 tool）→ 營運儀表板的分頁。
// 「依名稱找客戶」「依名稱找料號」只是查找的步驟，不列；「訂單詳情」連到那張銷售訂單。
const TOOL_TABS = {
  接單與營收: 'sales',
  出貨明細: 'sales',
  新增接單明細: 'sales',
  核准取消明細: 'sales',
  未出貨明細: 'backlog',
  缺貨與採購: 'shortage',
  交易降溫: 'cooling',
  應收與逾期: 'receivable',
}

export const SOURCE_TYPE_LABELS = {
  CUSTOMER: '客戶',
  ITEM: '料號',
  SUPPLIER: '供應商',
  SALES_ORDER: '銷售訂單',
  PURCHASE_ORDER: '採購單',
  RECEIVABLE: '應收帳款',
}

// 回答是純文字：先一兩句結論，之後每個重點一行、以「・」開頭（12 號文件 §10.3）。
// 重點多半寫成「營收：本期營收……」，冒號前的標籤另外標出來，畫面加粗方便掃讀；文字內容不變。
const LABEL_MAX_LENGTH = 12

function pointOf(text) {
  const at = text.indexOf('：')
  return at > 0 && at <= LABEL_MAX_LENGTH
    ? { label: text.slice(0, at + 1), text: text.slice(at + 1) }
    : { label: '', text }
}

export function answerBlocks(answer) {
  const blocks = []
  for (const raw of (answer ?? '').split('\n')) {
    const line = raw.trim()
    if (!line) continue
    if (line.startsWith('・')) {
      const point = pointOf(line.slice(1).trim())
      const last = blocks.at(-1)
      if (last?.type === 'list') last.items.push(point)
      else blocks.push({ type: 'list', items: [point] })
    } else {
      blocks.push({ type: 'text', text: line })
    }
  }
  return blocks
}

// 相關資料：回答引用的客戶、料號、單據，連到各自的詳情頁；沒有查看權限的只顯示文字
export function sourceLink(source, hasPermission) {
  const link = SUMMARY_SOURCE_LINKS[source.type]
  return link && hasPermission(link.permission)
    ? { name: link.route, params: { id: source.id } }
    : null
}

// 分析：這一輪查了哪些分析，連到營運儀表板對應的分頁。
// 儀表板只能指定分頁，期間與客戶帶不過去，所以把查詢條件寫在旁邊。
// 條件裡的客戶、料號是來源編號（例如 CUSTOMER:12），用這段對話引用過的來源換成名稱，換不到就不顯示。
// sources：這段對話所有回答引用過的來源（refId → 來源）
export function analysisReferences(toolCalls, sources, hasPermission) {
  const result = new Map()
  for (const call of toolCalls ?? []) {
    const args = call.arguments ?? {}
    let entry = null
    if (call.tool === '訂單詳情') {
      entry = orderReference(args['訂單'], sources, hasPermission)
    } else if (TOOL_TABS[call.tool]) {
      const tab = ANALYTICS_TABS.find((t) => t.id === TOOL_TABS[call.tool])
      const names = ['客戶', '料號'].map((key) => sources.get(args[key])?.name).filter(Boolean)
      const period = args['起日'] && args['迄日'] ? `${args['起日']}～${args['迄日']}` : ''
      entry = {
        label: tab.label,
        note: [period, ...names].filter(Boolean).join('・'),
        to: tab.permissions.some(hasPermission)
          ? { name: 'dashboard', query: { tab: tab.id } }
          : null,
      }
    }
    if (entry) result.set(`${entry.label}|${entry.note}`, entry)
  }
  return [...result.values()]
}

// 「訂單詳情」的參數是單號（SO-000345）或來源編號（SO:345）
function orderReference(value, sources, hasPermission) {
  if (!value) return null
  const source = sources.get(value) ?? [...sources.values()].find((s) => s.code === value) ?? null
  const match = /^SO:(\d+)$/.exec(value)
  const id = source?.id ?? (match ? Number(match[1]) : null)
  return {
    label: '訂單詳情',
    note: source?.code ?? (match ? '' : value),
    to:
      id && hasPermission(SUMMARY_SOURCE_LINKS.SALES_ORDER.permission)
        ? { name: SUMMARY_SOURCE_LINKS.SALES_ORDER.route, params: { id } }
        : null,
  }
}
