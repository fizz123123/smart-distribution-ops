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
// 圖表用的資料可能來自別支分析 API（例如客戶貢獻用接單與營收），由父元件在切換時載入，這裡只從 resources 取。
// 點「明細」或優先關注的項目，會請父元件切到對應的分頁籤（navigate）。
const props = defineProps({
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
  trend: '固定近六個月，不跟著所選期間改變；本月累計到今天。',
  composition: '新增與取消依各自的核准日期歸屬月份。固定近六個月。',
  'customer-contribution': '本期對前期，營收增加與減少最多各前三名；沒有變化的不列入。',
  'item-contribution': '本期對前期，營收增加與減少最多各前三名；沒有變化的不列入。',
  backlog: '目前已核准訂單還沒出貨的金額，不跟著所選期間改變。',
  suppliers: '依後端排序顯示前 10 家；完整資料請看「供應商表現」。',
  cooling: '顯示前 10 位算得出交易週期的客戶；資料不足的客戶在完整清單裡。',
  receivable: '未收餘額依到期日分組，包含還沒經財務確認的應收。',
}

function step(n) {
  emit('update:chartId', CHARTS[(index.value + n + CHARTS.length) % CHARTS.length].id)
}

const firstShortage = computed(() => props.data.pending.shortages.items[0])
</script>

<template>
  <div class="featured">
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

    <aside class="card priority" aria-labelledby="priority-heading">
      <div class="ana-section-heading">
        <h2 id="priority-heading">優先關注</h2>
        <span class="ana-muted note">截至 {{ dateText(data.asOf) }}</span>
      </div>
      <button type="button" class="priority-item" @click="emit('navigate', 'shortage')">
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
      <button type="button" class="priority-item" @click="emit('navigate', 'cooling')">
        <AppIcon name="user" class="lead-icon" />
        <span class="body">
          <span class="title">
            交易降溫 <strong>{{ data.pending.coolingCustomers.totalCount }} 位客戶</strong>
          </span>
          <small>高風險 {{ cards.cooling.highCount }} 位</small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <button type="button" class="priority-item" @click="emit('navigate', 'receivable')">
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
      <p class="ana-footnote">點一項會切到對應的分析分頁。</p>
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
  font-size: 13px;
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
  font-size: 12.5px;
  text-align: center;
  color: var(--ink-3);
}

.chart-period {
  margin-left: 10px;
  font-size: 12.5px;
  font-weight: 400;
  color: var(--ink-3);
}

.note {
  font-size: 12.5px;
}

/* 優先關注：一列一項，整列可以點 */
.priority-item {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 12px 10px;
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
  color: var(--accent);
}

.body {
  flex: 1;
  min-width: 0;
}

.title {
  display: block;
  font-size: 14px;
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
  font-size: 12.5px;
  color: var(--ink-3);
}

@media (max-width: 1100px) {
  .featured {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
