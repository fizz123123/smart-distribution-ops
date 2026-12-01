// 出貨單：串接後端的 /api/v1/delivery-orders 與 /sales-orders/{id}/delivery-orders（DeliveryOrderController）。
// 欄位依後端 DTO：DeliveryOrderSummaryResponse、DeliveryOrderDetailResponse。回應都不含價格。
// 數量用銷售單明細的單位；出貨單草稿不能修改（D-070），通知錯了就撤回再重新通知。
import http from './http'

/**
 * 通知出貨：POST /sales-orders/{id}/delivery-orders（只限已核准的銷售單；分批出貨就是分次通知）
 * 每行數量不能超過「已預留－已排進其他出貨單」，超過時後端回覆上限（庫存基準單位）
 * @param {{ plannedShipmentDate, remark, lines: { salesOrderLineId, plannedQuantity }[] }} body
 */
export async function createDeliveryOrder(salesOrderId, body) {
  const { data } = await http.post(`/sales-orders/${salesOrderId}/delivery-orders`, body)
  return data
}

// GET /delivery-orders?keyword=&status=&salesOrderId=&page=&size=&sort=：出貨單清單（keyword 只比對 DO 編號）
export async function fetchDeliveryOrders(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/delivery-orders', { params })
  return data
}

// GET /delivery-orders/{id}：出貨單詳情
export async function fetchDeliveryOrder(id) {
  const { data } = await http.get(`/delivery-orders/${id}`)
  return data
}

// 撤回通知：POST /delivery-orders/{id}/withdraw（只限自己通知、還沒揀貨的出貨單，不用原因）
export async function withdrawDeliveryOrder(id, { version }) {
  const { data } = await http.post(`/delivery-orders/${id}/withdraw`, { version })
  return data
}

// 作廢：POST /delivery-orders/{id}/void（待揀貨、待交車可以作廢；待交車的出貨單 PDF 一起作廢）
export async function voidDeliveryOrder(id, { reason, version }) {
  const { data } = await http.post(`/delivery-orders/${id}/void`, { reason, version })
  return data
}

/**
 * 完成揀貨並產生出貨單：POST /delivery-orders/{id}/ready
 * 每一行都要回報一次，0 ≤ 實際量 ≤ 預計量，至少一行大於 0（D-071）
 * @param {{ lines: { deliveryOrderLineId, actualQuantity }[], version }} body
 */
export async function readyDeliveryOrder(id, body) {
  const { data } = await http.post(`/delivery-orders/${id}/ready`, body)
  return data
}

// 出貨過帳：POST /delivery-orders/{id}/post（實際出貨日不能晚於今天；扣庫存並建立應收草稿）
export async function postDeliveryOrder(id, { actualShipmentDate, version }) {
  const { data } = await http.post(`/delivery-orders/${id}/post`, { actualShipmentDate, version })
  return data
}

// 下載出貨單 PDF：GET /delivery-orders/{id}/document（完成揀貨後才有；作廢的檔名結尾是 -voided）
// 後端的 CORS 沒有開放 Content-Disposition 給瀏覽器讀，讀不到檔名時用 fallbackName
export async function downloadDeliveryOrderDocument(id, fallbackName) {
  const response = await http.get(`/delivery-orders/${id}/document`, { responseType: 'blob' })
  const disposition = response.headers['content-disposition'] ?? ''
  const filename = disposition.match(/filename="?([^";]+)"?/)?.[1] ?? fallbackName
  return { blob: response.data, filename }
}
