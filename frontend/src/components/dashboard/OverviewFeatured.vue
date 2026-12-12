<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import AnalyticsChart from '@/components/dashboard/AnalyticsChart.vue'
import AnalyticsState from '@/components/dashboard/AnalyticsState.vue'
import { chartEmpty, chartOption } from '@/components/dashboard/chartOptions'
import { CHARTS } from '@/config/analytics'
import { dateText, formatNumber, rangeText } from '@/utils/analyticsFormat'
import { formatMoney } from '@/utils/format'

// 營運總覽六張卡下面的一排：左邊是可以切換的圖表，右邊是「優先關注」。
// 營運摘要在儀表板自己的分頁籤（AI-01），不放在總覽。
// 圖表用的資料可能來自別支分析 API（例如客戶貢獻用接單與營收），由父元件在切換時載入，這裡只從 resources 取。
// 點「明細」或優先關注的項目，會請父元件切到對應的分頁籤（navigate）。
const props = defineProps({
  fill: { type: Boolean, default: false }, // 營運總覽固定在畫面高度時，圖表吃掉剩下的高度
  data: { type: Object, required: true }, // OverviewAnalysisResponse
  resources: { type: Object, required: true }, // useAnalytics 的 resources
  chartId: { type: String, required: true },
})
const emit = defineEmits(['navigate', 'update:chartId', 'retry'])

const cards = computed(() => props.data.cards)
const chart = computed(() => CHARTS.find((c) => c.id === props.chartId) ?? CHARTS[0])
const chartState = computed(() => props.resources[chart.value.resource])
const index = computed(() => CHARTS.indexOf(chart.value))

// 這張圖的時間範圍，顯示在標題旁
const chartPeriod = computed(() => {
  if (chart.value.time === 'trend') {
    const trend = chartState.value.data?.trend
    return trend?.length ? `${trend[0].month}～${trend.at(-1).month}` : '近六個月'
  }
  if (chart.value.time === 'period') return rangeText(props.data.period)
  return `${chart.value.time === 'six-months' ? '近六個月，' : ''}截至 ${dateText(props.data.asOf)}`
})

const CHART_NOTES = {
  trend: '固定顯示近六個月，不隨所選期間變動；本月累計至今日。',
  composition: '新增與取消依各自的核准日期歸屬月份。固定近六個月。',
  'customer-contribution': '本期對前期，營收增加與減少最多各前三名；無變化者不列入。',
  'item-contribution': '本期對前期，營收增加與減少最多各前三名；無變化者不列入。',
  backlog: '目前已核准訂單尚未出貨的金額，不隨所選期間變動。',
  suppliers: '顯示表現排名前 10 家；完整資料請參閱「供應商表現」。',
  cooling: '顯示前 10 位可計算交易週期的客戶；資料不足的客戶列於完整清單。',
  receivable: '未收餘額依到期日分組，包含未經財務確認的應收。',
}

function step(n) {
  emit('update:chartId', CHARTS[(index.value + n + CHARTS.length) % CHARTS.length].id)
}

const firstShortage = computed(() => props.data.pending.shortages.items[0])

// 優先關注：有項目時圖示與數字改紅色，沒有時維持原樣
const alerts = computed(() => ({
  shortage: props.data.pending.shortages.totalCount > 0,
  cooling: props.data.pending.coolingCustomers.totalCount > 0,
  receivable: cards.value.overdueReceivables.count > 0,
}))
// 有項目要處理時標題圖示是紅色，都沒有時變灰
const alertCount = computed(() => Object.values(alerts.value).filter(Boolean).length)
</script>

<template>
  <div class="featured" :class="{ fill }">
    <section class="card chart-panel" aria-label="營運圖表">
      <div class="switcher">
        <label class="pick">
          <span class="ana-muted">圖表</span>
          <el-select
            :model-value="chartId"
            aria-label="選擇圖表"
            class="pick-select"
            @change="emit('update:chartId', $event)"
          >
            <el-option v-for="c in CHARTS" :key="c.id" :label="c.label" :value="c.id" />
          </el-select>
        </label>
        <div class="pager">
          <button type="button" class="icon-btn" aria-label="上一張圖表" @click="step(-1)">
            <AppIcon name="chevronLeft" :size="18" />
          </button>
          <span class="mono position">{{ index + 1 }} / {{ CHARTS.length }}</span>
          <button type="button" class="icon-btn" aria-label="下一張圖表" @click="step(1)">
            <AppIcon name="chevronRight" :size="18" />
          </button>
        </div>
      </div>

      <div class="ana-section-heading">
        <h2>
          {{ chart.label }}<span class="chart-period">{{ chartPeriod }}</span>
        </h2>
        <button type="button" class="ana-text-btn" @click="emit('navigate', chart.tab)">
          明細<AppIcon name="chevronRight" :size="15" />
        </button>
      </div>
      <AnalyticsState :state="chartState" @retry="emit('retry', chart.resource)">
        <AnalyticsChart
          :option="chartOption(chart.id, chartState.data)"
          :empty="chartEmpty(chart.id, chartState.data)"
          :label="chart.label"
        />
      </AnalyticsState>
      <p class="ana-footnote">{{ CHART_NOTES[chart.id] }}</p>
    </section>

    <aside
      class="card priority"
      :class="{ 'has-alerts': alertCount > 0 }"
      aria-labelledby="priority-heading"
    >
      <div class="ana-section-heading">
        <h2 id="priority-heading" class="priority-title">
          <AppIcon name="alert" :size="18" class="title-icon" />優先關注
        </h2>
        <span class="ana-muted note">截至 {{ dateText(data.asOf) }}</span>
      </div>
      <button
        type="button"
        class="priority-item"
        :class="{ alert: alerts.shortage }"
        @click="emit('navigate', 'shortage')"
      >
        <AppIcon name="box" class="lead-icon" />
        <span class="body">
          <span class="title">
            缺貨與履約風險 <strong>{{ data.pending.shortages.totalCount }} 個料號</strong>
          </span>
          <small>
            {{ cards.shortageImpact.itemCount }} 個料號影響履約<template
              v-if="firstShortage?.earliestDeliveryDate"
              >，最早交期 {{ firstShortage.earliestDeliveryDate }}</template
            >
          </small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <button
        type="button"
        class="priority-item"
        :class="{ alert: alerts.cooling }"
        @click="emit('navigate', 'cooling')"
      >
        <AppIcon name="user" class="lead-icon" />
        <span class="body">
          <span class="title">
            交易降溫 <strong>{{ data.pending.coolingCustomers.totalCount }} 位客戶</strong>
          </span>
          <small>高風險 {{ cards.cooling.highCount }} 位</small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <button
        type="button"
        class="priority-item"
        :class="{ alert: alerts.receivable }"
        @click="emit('navigate', 'receivable')"
      >
        <AppIcon name="clock" class="lead-icon" />
        <span class="body">
          <span class="title">
            逾期應收 <strong>{{ formatNumber(cards.overdueReceivables.count) }} 筆</strong>
          </span>
          <small>
            {{ formatMoney(cards.overdueReceivables.outstandingAmount) }} 元・其中未確認
            {{ cards.overdueReceivables.unconfirmedCount }} 筆
          </small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <p class="ana-footnote">點選項目可切換至對應的分析分頁。</p>
    </aside>
  </div>
</template>

<style scoped>
.featured {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 1fr);
  gap: var(--gap);
}

.chart-panel,
.priority {
  padding: 16px 18px;
}

/* 優先關注和左邊的圖表一樣高：同一列的格子自動撐成一樣高，圖表或說明文字變長時也會跟著對齊。
   項目排在上方，「點選項目可切換至…」的說明固定在底部 */
.priority {
  display: flex;
  flex-direction: column;
}

/* 有項目要處理：標題圖示改紅色 */
.priority-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.title-icon {
  color: var(--ink-3);
}

.has-alerts .title-icon {
  color: var(--danger);
}

.priority > .ana-footnote {
  margin-top: auto;
  padding-top: 8px;
}

/* 營運總覽固定在畫面高度（fill）：圖表吃掉卡片裡剩下的高度，最矮 180px */
@media (min-width: 1101px) {
  .featured.fill .chart-panel {
    display: flex;
    flex-direction: column;
    min-height: 0;
  }

  .featured.fill .chart-panel :deep(.chart-box) {
    flex: 1 1 0;
    height: auto !important;
    min-height: 180px;
  }
}

/* 圖表切換：左邊下拉選圖表，右邊上一張、下一張 */
.switcher {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 16px;
  margin-bottom: 14px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--line-soft);
}

.pick {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
}

.pick-select {
  width: 220px;
}

.pager {
  display: flex;
  align-items: center;
  gap: 4px;
}

.position {
  min-width: 48px;
  font-size: 13.5px;
  text-align: center;
  color: var(--ink-3);
}

.chart-period {
  margin-left: 10px;
  font-size: 13.5px;
  font-weight: 400;
  color: var(--ink-3);
}

.note {
  font-size: 13.5px;
}

/* 優先關注：一列一項，整列可以點 */
.priority-item {
  display: flex;
  align-items: center;
  gap: 14px;
  width: 100%;
  padding: 11px 10px;
  border: 0;
  border-top: 1px solid var(--line-soft);
  border-radius: 0;
  background: none;
  text-align: left;
  color: var(--ink-3);
}

.priority-item:hover {
  background: var(--subtle);
}

.lead-icon {
  flex: none;
  color: var(--ink-2); /* 同文字的深灰，項目裡只用深色和紅色兩種 */
}

.body {
  flex: 1;
  min-width: 0;
}

.title {
  display: block;
  font-size: 16px;
  font-weight: 600;
  color: var(--ink);
}

.title strong {
  margin-left: 6px;
  color: var(--accent-strong);
}

.body small {
  display: block;
  margin-top: 2px;
  font-size: 14px;
  color: var(--ink-3);
}

/* 有項目要處理：數字用紅色標籤框起來；整列維持白底 */
.priority-item.alert .title strong {
  padding: 1px 8px;
  border-radius: var(--r-xs);
  background: var(--danger-soft);
  font-size: 14.5px;
  color: var(--danger);
}

@media (max-width: 1100px) {
  .featured {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
