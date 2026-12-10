// 營運分析的顯示格式與小工具。數字都由後端算好，這裡只轉成畫面上的文字，或整理成表格、查詢要的形狀。

// 數量、筆數、天數：千分位，最多幾位小數；沒有值顯示「—」，不用 0 代替
export const formatNumber = (value, digits = 0) =>
  value == null ? '—' : Number(value).toLocaleString('zh-TW', { maximumFractionDigits: digits })

// 比率是小數（0.85 代表 85%），最多 1 位小數
export const formatPercent = (value) =>
  value == null ? '—' : `${formatNumber(Number(value) * 100, 1)}%`

export const dateText = (value) => value || '—'
export const rangeText = (period) => (period ? `${period.from}～${period.to}` : '—')

// 變化的好壞：增加是好事時 positive；取消額這種「增加是壞事」的指標傳 adverse
export function deltaTone(change, adverse = false) {
  if (change == null || Number(change) === 0) return 'neutral'
  return Number(change) > 0 !== adverse ? 'positive' : 'negative'
}

// 客戶或商品的營收貢獻：後端給增加、減少最多各三名，合成一張表（增加在前）
export function contributionRows(data, tab) {
  const key = tab === 'customer-contribution' ? 'customer' : 'item'
  return [
    ...(data?.contributions?.[`${key}Increases`] ?? []),
    ...(data?.contributions?.[`${key}Decreases`] ?? []),
  ]
}

// 交易降溫的等級文字；交易日不夠時後端不給等級，顯示資料不足
export function coolingLabel(row) {
  if (!row.active) return '客戶停用'
  if (row.level === 'HIGH') return '高風險'
  if (row.level === 'MEDIUM') return '中風險'
  return row.note ? '資料不足' : '未達警示'
}

/**
 * 來源明細的查詢參數。只送後端有支援的條件；未出貨是目前狀態，不能帶期間。
 * @param kind revenue、newOrder、cancellation、backlog
 * @param period { from, to }；null 代表用後端的預設期間
 * @param page 畫面的頁碼（從 1 開始）
 */
export function sourceParams(kind, period, filters = {}, page = 1, size = 20) {
  const result = { page: page - 1, size }
  const keys = ['customerId', 'companyItemId', 'responsibleSalesUserId']
  if (kind === 'backlog') keys.push('supplyStatus', 'overdueOnly')
  else if (period) Object.assign(result, { from: period.from, to: period.to })
  for (const key of keys) {
    if (filters[key] != null && filters[key] !== '') result[key] = filters[key]
  }
  return result
}

// 圖表給螢幕閱讀器的文字說明：把每個系列的數字念出來
export function chartDescription(option, label, empty = false) {
  if (!option || empty) return `${label}。目前沒有可顯示的圖表資料。`
  const categoryAxis = [option.xAxis, option.yAxis].find((axis) => axis?.type === 'category')
  const valueAxis = [option.xAxis, option.yAxis].find((axis) => axis?.type === 'value')
  const suffix = valueAxis?.axisLabel?.formatter === '{value}%' ? '%' : ''
  const series = (option.series ?? []).map((item) => {
    const values = (categoryAxis?.data ?? []).map((category, index) => {
      const datum = item.data?.[index]
      const value = datum != null && typeof datum === 'object' ? datum.value : datum
      const text =
        value == null || !Number.isFinite(Number(value))
          ? '資料不足'
          : formatNumber(value, 2) + suffix
      return `${category}：${text}`
    })
    return `${item.name}，${values.join('；')}`
  })
  return `${label}。${series.join('。')}。`
}
