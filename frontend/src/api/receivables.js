// 應收帳款：串接後端的 /api/v1/receivables 與 /customers/{id}/open-receivables（ReceivableController）。
// 欄位依後端 DTO：ReceivableSummaryResponse、ReceivableDetailResponse、OutstandingReceivableResponse。
// 應收由出貨過帳自動產生（待確認），前端不能新增；金額一律是 TWD 整數元，表頭含稅、明細未稅。
import http from './http'

// GET /receivables?keyword=&status=&dueStatus=&customerId=&page=&size=&sort=：應收清單
// keyword 比對應收編號、DO 編號、SO 編號、發票號碼；dueStatus 是逾期或 7 天內到期（後端每次依今天判斷）
export async function fetchReceivables(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/receivables', { params })
  return data
}

// GET /receivables/{id}：應收詳情（含明細與被哪些收款核銷，作廢的收款也列出）
export async function fetchReceivable(id) {
  const { data } = await http.get(`/receivables/${id}`)
  return data
}

// GET /customers/{id}/open-receivables：登錄收款時列出這個客戶還沒收清的應收（已確認，依到期日排序）
export async function fetchOpenReceivables(customerId) {
  const { data } = await http.get(`/customers/${customerId}/open-receivables`)
  return data
}

// 確認應收：POST /receivables/{id}/confirm（只限待確認；發票號碼 2 個英文字母加 8 位數字，日期不能晚於今天）
export async function confirmReceivable(
  id,
  { externalInvoiceNumber, externalInvoiceDate, version },
) {
  const { data } = await http.post(`/receivables/${id}/confirm`, {
    externalInvoiceNumber,
    externalInvoiceDate,
    version,
  })
  return data
}

// 更正外部發票：PATCH /receivables/{id}/external-invoice（已確認後，只能改號碼與日期，要填原因）
export async function correctExternalInvoice(
  id,
  { externalInvoiceNumber, externalInvoiceDate, reason, version },
) {
  const { data } = await http.patch(`/receivables/${id}/external-invoice`, {
    externalInvoiceNumber,
    externalInvoiceDate,
    reason,
    version,
  })
  return data
}
