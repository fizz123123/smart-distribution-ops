// 儀表板的圖表：ECharts 只載入用到的圖表種類與元件，打包比較小（vue-echarts 的按需引入寫法）。
// 之後新增圖表種類時，在這裡的 use() 補上。
import { BarChart, GaugeChart, LineChart, PieChart } from 'echarts/charts'
import { AriaComponent, GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import VChart from 'vue-echarts'

use([
  CanvasRenderer,
  BarChart,
  GaugeChart,
  LineChart,
  PieChart, // 缺料影響卡的圓環（分兩段）
  GridComponent,
  LegendComponent,
  TooltipComponent,
  AriaComponent,
])

// ECharts 畫在 canvas 上，不能直接用 CSS 變數；這裡讀 tokens.css 的值，顏色只維護一份
export function token(name) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

export default VChart
