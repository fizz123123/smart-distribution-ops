// 採購單：串接後端的 /api/v1/purchase-orders（PurchaseOrderController）。
// 欄位依後端 DTO：PurchaseOrderSummaryResponse、PurchaseOrderDetailResponse。
// 核准與退回不在這裡，走核准作業（/approval-requests）。
import http from './http'

// GET /purchase-orders?keyword=&status=&supplierId=&page=&size=：採購單清單（keyword 只比對 PO 編號）
export async function fetchPurchaseOrders(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/purchase-orders', { params })
  return data
}

// GET /purchase-orders/{id}：採購單詳情（含明細、收貨進度與收貨紀錄）
export async function fetchPurchaseOrder(id) {
  const { data } = await http.get(`/purchase-orders/${id}`)
  return data
}

/**
 * 建立草稿：POST /purchase-orders（草稿只要求供應商；到貨日、明細與單價送審時才檢查）
 * @param {{ supplierId, expectedArrivalDate, remark,
 *   lines: { companyItemId, salesOrderLineId, quantity, unit, unitPriceExcludingTax }[] }} body
 */
export async function createPurchaseOrder(body) {
  const { data } = await http.post('/purchase-orders', body)
  return data
}

// 修改草稿：PUT /purchase-orders/{id}（只限草稿與退回；整份取代，明細全部重新送出）
export async function updatePurchaseOrder(id, body) {
  const { data } = await http.put(`/purchase-orders/${id}`, body)
  return data
}

// GET /purchase-orders/last-price：同一供應商、商品、單位最近一次核准的未稅單價（沒有時為 null）
export async function fetchLastPurchasePrice({ supplierId, companyItemId, unit }) {
  const { data } = await http.get('/purchase-orders/last-price', {
    params: { supplierId, companyItemId, unit },
  })
  return data.unitPriceExcludingTax
}

// 送審：POST /purchase-orders/{id}/submit（預計到貨日、明細與每一行單價都要有）
export async function submitPurchaseOrder(id, { version }) {
  const { data } = await http.post(`/purchase-orders/${id}/submit`, { version })
  return data
}

// 放棄草稿：POST /purchase-orders/{id}/cancel-draft（只限草稿與退回，不用原因）
export async function cancelPurchaseOrderDraft(id, { version }) {
  const { data } = await http.post(`/purchase-orders/${id}/cancel-draft`, { version })
  return data
}

// 取消已下單的 PO：POST /purchase-orders/{id}/cancel（只限已下單且還沒收貨；正式 PDF 會作廢）
export async function cancelPurchaseOrder(id, { reason, version }) {
  const { data } = await http.post(`/purchase-orders/${id}/cancel`, { reason, version })
  return data
}

// 短收結案：POST /purchase-orders/{id}/close-short（只限部分到貨；沒到的不再等）
export async function closePurchaseOrderShort(id, { reason, version }) {
  const { data } = await http.post(`/purchase-orders/${id}/close-short`, { reason, version })
  return data
}

/**
 * 依供應商批次建立草稿：POST /purchase-orders/batch-drafts（最多 100 筆）。
 * 一家供應商一張草稿，每筆都關聯原本的訂單明細；單價帶入最近一次核准單價。回傳建立的草稿（PO 詳情）。
 * 錯誤訊息的「第 N 行」是送出的第 N 筆。
 * @param {Array<{ salesOrderLineId, supplierId, quantity }>} lines supplierId 不填就用偏好供應商；數量是基準單位
 */
export async function createPurchaseOrderBatchDrafts(lines) {
  const { data } = await http.post('/purchase-orders/batch-drafts', { lines })
  return data
}

// 下載正式 PDF：GET /purchase-orders/{id}/document（核准後才有；作廢的檔名結尾是 -voided）
// 後端的 CORS 沒有開放 Content-Disposition 給瀏覽器讀，讀不到檔名時用 fallbackName
export async function downloadPurchaseOrderDocument(id, fallbackName) {
  const response = await http.get(`/purchase-orders/${id}/document`, { responseType: 'blob' })
  const disposition = response.headers['content-disposition'] ?? ''
  const filename = disposition.match(/filename="?([^";]+)"?/)?.[1] ?? fallbackName
  return { blob: response.data, filename }
}
