// 營運助理：串接後端的 /api/v1/ai/assistant/conversations（AssistantController）。
// 欄位依後端 DTO：ConversationResponse、ConversationListItemResponse、TurnResponse。
// 回答是同步的：送出後要等查詢與整理完成才回應，一般 5～15 秒（12 號文件 §10.3）；
// 共用的逾時 15 秒不夠，送出問題的兩支另外放寬。查詢失敗時照樣回 201，那一輪的 status 是 FAILED。
import http from './http'

const ASK_TIMEOUT = 180000

// POST /ai/assistant/conversations：用第一個問題開始新對話，回整段對話（含第一輪）
export async function startAssistantConversation(question) {
  const { data } = await http.post(
    '/ai/assistant/conversations',
    { question },
    { timeout: ASK_TIMEOUT },
  )
  return data
}

// POST /ai/assistant/conversations/{id}/turns：在同一段對話裡追問，回新的一輪
export async function askAssistant(conversationId, question) {
  const { data } = await http.post(
    `/ai/assistant/conversations/${conversationId}/turns`,
    { question },
    { timeout: ASK_TIMEOUT },
  )
  return data
}

// GET /ai/assistant/conversations?page=&size=：自己的對話清單，依最後提問時間新到舊
export async function fetchAssistantConversations(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/ai/assistant/conversations', { params })
  return data
}

// GET /ai/assistant/conversations/{id}：一段對話的每一輪問答，依提問順序；別人的對話回 404
export async function fetchAssistantConversation(id) {
  const { data } = await http.get(`/ai/assistant/conversations/${id}`)
  return data
}
