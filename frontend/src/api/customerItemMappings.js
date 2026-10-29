// 客戶料號對應：串接後端的 /api/v1/customer-item-mappings（CustomerItemMappingController）。
import http from './http'

// GET /customer-item-mappings?customerId=&keyword=&status=&page=&size=：客戶料號對應清單
export async function fetchCustomerItemMappings(params = { page: 0, size: 100 }) {
  const { data } = await http.get('/customer-item-mappings', { params })
  return data
}
