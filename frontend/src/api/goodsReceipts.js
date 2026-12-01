// 收貨入庫：串接後端的 /api/v1/goods-receipts 與 /purchase-orders/{id}/goods-receipts（GoodsReceiptController）。
// 欄位依後端 DTO：OpenPurchaseOrderResponse、GoodsReceiptSummaryResponse、GoodsReceiptResponse。
// 回應都不含採購單價；倉管沒有查看採購單的權限，收貨需要的資料都從這裡取得。
import http from './http'

// GET /goods-receipts/open-purchase-orders?page=&size=&sort=：待收貨的採購單（已下單、部分到貨），
// 每張附明細的訂購、已合格入庫與未結數量（採購單位）。沒有搜尋與篩選，可以排序
export async function fetchOpenPurchaseOrders(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/goods-receipts/open-purchase-orders', { params })
  return data
}

// GET /goods-receipts?purchaseOrderId=&page=&size=：收貨紀錄（新的在前；沒有明細）
export async function fetchGoodsReceipts(params = { page: 0, size: 20 }) {
  const { data } = await http.get('/goods-receipts', { params })
  return data
}

// GET /goods-receipts/{id}：收貨單詳情（每行的實收、合格、損壞、規格不符與異常原因）
export async function fetchGoodsReceipt(id) {
  const { data } = await http.get(`/goods-receipts/${id}`)
  return data
}

/**
 * 過帳收貨：POST /purchase-orders/{id}/goods-receipts（建立即過帳，之後不能修改或沖銷）
 * 數量用採購單明細的單位；實收＝合格＋損壞＋規格不符，有損壞或規格不符時要填原因
 * @param {{ receivedDate, lines: { purchaseOrderLineId, receivedQuantity, acceptedQuantity,
 *   damagedQuantity, nonconformingQuantity, exceptionReason }[] }} body
 */
export async function postGoodsReceipt(purchaseOrderId, body) {
  const { data } = await http.post(`/purchase-orders/${purchaseOrderId}/goods-receipts`, body)
  return data
}
