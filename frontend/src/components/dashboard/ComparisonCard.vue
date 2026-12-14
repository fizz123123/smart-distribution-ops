<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import VChart, { token } from '@/components/dashboard/echarts'
import {
  ANALYTICS_NOTE_LABELS,
  changeDirection,
  formatChangeRate,
  formatSignedMoney,
} from '@/config/analytics'
import { useCountUp } from '@/composables/useCountUp'
import { formatMoney } from '@/utils/format'

// 總覽的比較卡（營收、淨接單）：本期金額、比前期的變化，下方用兩根直條畫前期和本期。
// metric 是後端的 MetricComparison：current、previous、change、changeRate、note。
// 前期是 0 時後端不給變化率，改顯示 note 的說明。
// 小卡只秀重點：金額不顯示小數；滑到直條上的提示框仍顯示到小數兩位。
const props = defineProps({
  title: { type: String, required: true },
  scope: { type: String, default: '' }, // 例如「未稅・本期」
  metric: { type: Object, required: true },
  actionable: { type: Boolean, default: false }, // 顯示「明細」按鈕，按了發出 open
})
defineEmits(['open'])

// 本期金額出現或改變時跳動到新的值
const shownCurrent = useCountUp(() => props.metric.current)

// 沒有變化率（只有說明文字）時不分漲跌，維持中性顏色
const direction = computed(() =>
  props.metric.changeRate === null ? 'flat' : changeDirection(props.metric.change),
)
// 變化額的漲跌：增加綠色、減少紅色、沒變化維持中性；前期是 0 時變化額仍然有意義，照正負號上色
const amountDirection = computed(() => changeDirection(props.metric.change))
const rateText = computed(() =>
  props.metric.changeRate === null
    ? ANALYTICS_NOTE_LABELS[props.metric.note] || ''
    : formatChangeRate(props.metric.changeRate),
)

// 直條：前期灰色、本期主色；淨接單可能是負的（取消比新單多），負的畫紅色、標籤放在下方
const option = computed(() => {
  const bar = (value, color) => {
    const n = Number(value)
    return {
      value: n,
      itemStyle: { color: n < 0 ? token('--danger') : color },
      label: { position: n < 0 ? 'bottom' : 'top' },
    }
  }
  return {
    animationDuration: 500,
    textStyle: { fontFamily: token('--font-sans') },
    grid: { left: 8, right: 8, top: 26, bottom: 26 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'none' },
      valueFormatter: (v) => formatMoney(v),
    },
    xAxis: {
      type: 'category',
      data: ['前期', '本期'],
      axisTick: { show: false },
      axisLine: { lineStyle: { color: token('--control-line') } },
      axisLabel: { color: token('--ink-2'), fontSize: 15 },
    },
    yAxis: { type: 'value', show: false },
    series: [
      {
        type: 'bar',
        name: props.title,
        barWidth: 40,
        itemStyle: { borderRadius: 4 },
        label: {
          show: true,
          color: token('--ink'),
          fontSize: 14.5,
          fontWeight: 600,
          formatter: ({ value }) => formatMoney(value, 0),
        },
        data: [
          bar(props.metric.previous, token('--ink-muted')),
          bar(props.metric.current, token('--accent')),
        ],
      },
    ],
  }
})
</script>

<template>
  <section class="card metric-card">
    <header class="metric-head">
      <h3>
        {{ title }}<span v-if="scope" class="scope">{{ scope }}</span>
      </h3>
      <span class="head-side">
        <span v-if="rateText" class="change" :class="direction">{{ rateText }}</span>
        <button
          v-if="actionable"
          type="button"
          class="ana-text-btn"
          :aria-label="`查看${title}明細`"
          @click="$emit('open')"
        >
          明細<AppIcon name="chevronRight" :size="15" />
        </button>
      </span>
    </header>
    <!-- 本期金額旁邊直接放比前期的變化額，增加綠色、減少紅色 -->
    <p class="value-row">
      <span class="value mono">{{ formatMoney(shownCurrent, 0) }}</span>
      <span class="delta" :class="amountDirection">
        <AppIcon v-if="amountDirection === 'up'" name="arrowUp" :size="14" />
        <AppIcon v-else-if="amountDirection === 'down'" name="arrowDown" :size="14" />
        <span class="mono">{{ formatSignedMoney(metric.change, 0) }}</span>
      </span>
    </p>
    <VChart
      class="chart"
      :option="option"
      autoresize
      :aria-label="`${title}：前期 ${formatMoney(metric.previous)}，本期 ${formatMoney(metric.current)}`"
      role="img"
    />
  </section>
</template>

<style scoped>
.metric-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 16px 18px 8px;
}

.metric-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.metric-head h3 {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ink-2);
}

.scope {
  font-size: 13px;
  font-weight: 400;
  color: var(--ink-3);
}

.head-side {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.change {
  padding: 2px 8px;
  border-radius: var(--r-xs);
  font-size: 13px;
  font-weight: 700;
  white-space: nowrap;
  color: var(--ink-3);
  background: var(--subtle);
}

.change.up {
  color: var(--success);
  background: var(--success-soft);
}

.change.down {
  color: var(--danger);
  background: var(--danger-soft);
}

/* 本期金額與變化額同一行；放不下時變化額換到下一行 */
.value-row {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 2px 12px;
}

.value {
  font-size: 24px;
  font-weight: 700;
  color: var(--ink);
}

.delta {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ink-3);
}

.delta.up {
  color: var(--success);
}

.delta.down {
  color: var(--danger);
}

.delta-label {
  margin-left: 3px;
  font-size: 13.5px;
  font-weight: 400;
  color: var(--ink-3);
}

.chart {
  height: 112px;
}
</style>
