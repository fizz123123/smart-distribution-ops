// 單位：串接後端的 /api/v1/units（UnitOfMeasureController）。後端固定 13 種，畫面顯示中文名稱。
import http from './http'

// GET /units：單位清單 [{ code, name, decimalPlaces }]
export async function fetchUnits() {
  const { data } = await http.get('/units')
  return data
}
