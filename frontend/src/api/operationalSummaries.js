// 營運摘要：串接後端的 /api/v1/ai/operational-summaries（OperationalSummaryController）。
// 欄位依後端 DTO：OperationalSummaryResponse、OperationalSummaryListItemResponse。
// 摘要在背景產生：送出後回「產生中」，之後查單筆直到狀態變成完成或失敗（12 號文件 §10.2）。
import http from './http'

// POST /ai/operational-summaries：用儀表板目前的期間產生摘要；from、to 都不帶時是本月至今。
// 包含哪些區塊由後端依產生者的分析權限決定。自己已經有一份產生中的會回 AI_SUMMARY_IN_PROGRESS。
export async function generateOperationalSummary({ from, to } = {}) {
  const { data } = await http.post('/ai/operational-summaries', { from, to })
  return data
}

// GET /ai/operational-summaries?page=&size=：摘要清單，依產生時間新到舊
// 只列自己產生的；有 AI_SUMMARY_VIEW_ALL 時列全部
export async function fetchOperationalSummaries(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/ai/operational-summaries', { params })
  return data
}

// GET /ai/operational-summaries/{id}：一份摘要的完整內容（完成時才有分析項目）
export async function fetchOperationalSummary(id) {
  const { data } = await http.get(`/ai/operational-summaries/${id}`)
  return data
}
