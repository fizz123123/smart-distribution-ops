// 營運分析各張圖的 ECharts 設定。資料都是後端算好的，這裡只決定怎麼畫；顏色取自 tokens.css。
// chartOption(id, data)：id 是分頁籤或總覽圖表的代號，data 是那支分析 API 的回傳。
import { token } from '@/components/dashboard/echarts'
import { AGING_LABELS, SHORTAGE_SUPPLY_STATUSES, SUPPLY_LABELS } from '@/config/analytics'
import { contributionRows, formatNumber } from '@/utils/analyticsFormat'

const numeric = (value) => (value == null ? null : Number(value))

// 畫的時候才讀顏色（CSS 變數要等頁面載入後才有值）
const palette = () => ({
  main: token('--accent'),
  second: token('--brand-teal'),
  muted: token('--ink-muted'),
  danger: token('--danger'),
  warning: token('--warning-strong'),
  good: token('--success'),
  label: token('--ink-3'),
  text: token('--ink-2'),
  grid: token('--line-soft'),
})

function base(c) {
  return {
    animationDuration: 400,
    color: [c.main, c.second, c.muted, c.danger],
    textStyle: { fontFamily: token('--font-sans'), fontSize: 14, color: c.text },
    tooltip: { trigger: 'axis', confine: true, textStyle: { fontSize: 14 } },
    grid: { left: 12, right: 20, top: 46, bottom: 16, containLabel: true },
    legend: {
      top: 0,
      right: 8,
      itemWidth: 12,
      itemHeight: 8,
      textStyle: { color: c.text, fontSize: 14 },
    },
  }
}

const axisOf = (c) => ({
  axisLine: { show: false },
  axisTick: { show: false },
  axisLabel: { color: c.text, fontSize: 14, hideOverlap: true },
  splitLine: { lineStyle: { color: c.grid } },
})

// 金額軸：一萬以上用「萬」當單位，刻度比較短；刻度最多約 4 格，圖表矮的時候字不會擠在一起
const moneyAxis = (c) => ({
  ...axisOf(c),
  type: 'value',
  splitNumber: 4,
  axisLabel: {
    ...axisOf(c).axisLabel,
    formatter: (v) => (Math.abs(v) >= 10000 ? `${formatNumber(v / 10000, 1)} 萬` : formatNumber(v)),
  },
})

const bar = (name, data, color) => ({
  name,
  type: 'bar',
  barMaxWidth: 28,
  itemStyle: { color, borderRadius: [3, 3, 0, 0] },
  data,
})

const line = (name, data, color, area = false) => ({
  name,
  type: 'line',
  symbolSize: 6,
  data,
  lineStyle: { width: 2 },
  itemStyle: { color },
  ...(area ? { areaStyle: { opacity: 0.06 } } : {}),
})

// 橫條圖：名稱在左邊，適合排名或分類
function horizontal(c, labels, series, percentAxis = false) {
  return {
    ...base(c),
    grid: { left: 12, right: 34, top: 42, bottom: 14, containLabel: true },
    xAxis: percentAxis
      ? {
          ...axisOf(c),
          type: 'value',
          max: 100,
          splitNumber: 4,
          axisLabel: { ...axisOf(c).axisLabel, formatter: '{value}%' },
        }
      : { ...moneyAxis(c), splitNumber: 4 },
    yAxis: {
      ...axisOf(c),
      type: 'category',
      inverse: true,
      data: labels,
      axisLabel: { ...axisOf(c).axisLabel, width: 136, overflow: 'truncate' },
      splitLine: { show: false },
    },
    series: series.map((item) => ({
      ...item,
      itemStyle: { ...item.itemStyle, borderRadius: [0, 3, 3, 0] },
    })),
  }
}

export function chartOption(id, data) {
  if (!data) return null
  const c = palette()

  // 近六個月趨勢：折線（淨接單、營收）或組成（新增、取消的直條加淨接單折線）
  if (id === 'trend' || id === 'composition') {
    const rows = data.trend ?? []
    return {
      ...base(c),
      xAxis: {
        ...axisOf(c),
        type: 'category',
        boundaryGap: id === 'composition',
        data: rows.map((r) => r.month),
      },
      yAxis: moneyAxis(c),
      series:
        id === 'trend'
          ? [
              line(
                '淨接單額',
                rows.map((r) => numeric(r.netOrderAmount)),
                c.main,
              ),
              line(
                '營收',
                rows.map((r) => numeric(r.revenue)),
                c.second,
                true,
              ),
            ]
          : [
              bar(
                '新增核准接單額',
                rows.map((r) => numeric(r.newOrderAmount)),
                c.muted,
              ),
              bar(
                '核准取消額',
                rows.map((r) => numeric(r.cancellationAmount)),
                c.danger,
              ),
              line(
                '淨接單額',
                rows.map((r) => numeric(r.netOrderAmount)),
                c.main,
              ),
            ],
    }
  }

  // 接單與營收：四個金額的本期、前期並排
  if (id === 'sales') {
    const keys = ['revenue', 'netOrderAmount', 'newOrderAmount', 'cancellationAmount']
    return {
      ...base(c),
      xAxis: {
        ...axisOf(c),
        type: 'category',
        data: ['營收', '淨接單額', '新增接單額', '取消額'],
        axisLabel: { ...axisOf(c).axisLabel, interval: 0 },
      },
      yAxis: moneyAxis(c),
      series: [
        bar(
          '本期',
          keys.map((k) => numeric(data.comparison?.[k]?.current)),
          c.main,
        ),
        bar(
          '前期',
          keys.map((k) => numeric(data.comparison?.[k]?.previous)),
          c.muted,
        ),
      ],
    }
  }

  // 客戶、商品的營收變化額：增加綠色、減少紅色
  if (id.endsWith('-contribution')) {
    const rows = contributionRows(data, id)
    return horizontal(
      c,
      rows.map((r) => r.name),
      [
        {
          name: '營收變化額',
          type: 'bar',
          barMaxWidth: 22,
          data: rows.map((r) => ({
            value: numeric(r.change),
            itemStyle: { color: Number(r.change) >= 0 ? c.good : c.danger },
          })),
        },
      ],
    )
  }

  // 未出貨金額依供應狀態；缺料的兩種狀態紅色
  if (id === 'backlog') {
    const rows = data.backlog?.bySupplyStatus ?? []
    return horizontal(
      c,
      rows.map((r) => SUPPLY_LABELS[r.status] ?? r.status),
      [
        bar(
          '未出貨金額',
          rows.map((r) => ({
            value: numeric(r.amount),
            itemStyle: { color: SHORTAGE_SUPPLY_STATUSES.includes(r.status) ? c.danger : c.main },
          })),
          c.main,
        ),
      ],
    )
  }

  // 缺貨：前 10 個料號的可支撐天數和採購週期
  if (id === 'shortage') {
    const rows = (data.items ?? []).slice(0, 10)
    return horizontal(
      c,
      rows.map((r) => r.itemCode),
      [
        bar(
          '可支撐天數',
          rows.map((r) => numeric(r.stock.coverageDays)),
          c.second,
        ),
        bar(
          '平均採購週期（天）',
          rows.map((r) => numeric(r.stock.averageLeadTimeDays)),
          c.muted,
        ),
      ],
    )
  }

  // 供應商：前 10 家的準時到貨率
  if (id === 'suppliers') {
    const rows = (data.suppliers ?? []).slice(0, 10)
    return horizontal(
      c,
      rows.map((r) => r.supplierName),
      [
        bar(
          '準時到貨率',
          rows.map((r) => (r.onTimeRate == null ? null : Number(r.onTimeRate) * 100)),
          c.main,
        ),
      ],
      true,
    )
  }

  // 交易降溫：前 10 位算得出週期的客戶，平均週期對照距上次交易天數（顏色跟著風險等級）
  if (id === 'cooling') {
    const rows = (data.customers ?? [])
      .filter((r) => r.active && r.averageCycleDays != null)
      .slice(0, 10)
    const levelColor = { HIGH: c.danger, MEDIUM: c.warning }
    return horizontal(
      c,
      rows.map((r) => r.customerName),
      [
        bar(
          '平均交易週期（天）',
          rows.map((r) => numeric(r.averageCycleDays)),
          c.muted,
        ),
        bar(
          '距上次交易（天）',
          rows.map((r) => ({
            value: r.daysSinceLastTrade,
            itemStyle: { color: levelColor[r.level] ?? c.second },
          })),
          c.second,
        ),
      ],
    )
  }

  // 應收帳齡：未逾期灰色，逾期紅色
  if (id === 'receivable') {
    const rows = data.aging ?? []
    return horizontal(
      c,
      rows.map((r) => AGING_LABELS[r.bucket] ?? r.bucket),
      [
        bar(
          '未收餘額',
          rows.map((r) => ({
            value: numeric(r.outstandingAmount),
            itemStyle: { color: r.bucket === 'NOT_DUE' ? c.muted : c.danger },
          })),
          c.danger,
        ),
      ],
    )
  }
  return null
}

// 沒有資料可以畫的時候顯示提示，不畫空的座標軸
export function chartEmpty(id, data) {
  if (!data) return true
  if (id === 'trend' || id === 'composition') return !data.trend?.length
  if (id.endsWith('-contribution')) return !contributionRows(data, id).length
  if (id === 'backlog') return !data.backlog?.bySupplyStatus?.length
  if (id === 'shortage') {
    return !data.items?.some(
      (r) => r.stock.coverageDays != null || r.stock.averageLeadTimeDays != null,
    )
  }
  if (id === 'suppliers') return !data.suppliers?.some((r) => r.onTimeRate != null)
  if (id === 'cooling') return !data.customers?.some((r) => r.active && r.averageCycleDays != null)
  if (id === 'receivable') return !data.aging?.length
  return false
}
