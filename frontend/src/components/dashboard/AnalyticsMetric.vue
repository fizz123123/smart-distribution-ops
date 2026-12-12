<script setup>
import AnalyticsDelta from '@/components/dashboard/AnalyticsDelta.vue'
import { useCountUp } from '@/composables/useCountUp'
import { formatNumber } from '@/utils/analyticsFormat'

// 分析分頁籤上方的數字卡：標題、大數字、較前期的變化（有給 metric 時）或說明（slot），最下面一行小字。
// tone：數字的顏色，positive 綠、negative 紅、warning 橘，不給就是一般。
const props = defineProps({
  title: { type: String, required: true },
  value: { type: [Number, String], default: null },
  unit: { type: String, default: '' },
  precision: { type: Number, default: 0 },
  metric: { type: Object, default: null }, // 後端的 MetricComparison
  tone: { type: String, default: '' },
  adverse: { type: Boolean, default: false },
  animate: { type: Boolean, default: true }, // false：數字直接顯示，不跳動（例如客戶位數這種小數字）
})

// 大數字出現或改變時跳動到新的值
const countedValue = useCountUp(() => (props.animate ? props.value : null))
</script>

<template>
  <article class="card metric">
    <h3>{{ title }}</h3>
    <p class="value mono" :class="tone ? `ana-${tone}` : ''">
      {{ formatNumber(animate ? countedValue : value, precision)
      }}<span v-if="unit && value != null" class="unit">{{ unit }}</span>
    </p>
    <p v-if="metric" class="change">
      <span class="ana-muted">較前期</span>
      <AnalyticsDelta :metric="metric" :adverse="adverse" />
    </p>
    <p v-else-if="$slots.default" class="change"><slot /></p>
    <p v-if="$slots.foot" class="metric-foot"><slot name="foot" /></p>
  </article>
</template>

<style scoped>
.metric {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 16px 18px;
}

h3 {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink-2);
}

.value {
  font-size: 24px;
  font-weight: 700;
}

/* 沒有指定 tone 才用一般的字色，有指定時用 analytics.css 的 ana- 顏色 */
.value:not(.ana-positive, .ana-negative, .ana-warning) {
  color: var(--ink);
}

.unit {
  margin-left: 4px;
  font-family: var(--font-sans);
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.change {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}

.metric-foot {
  margin-top: auto;
  padding-top: 4px;
  font-size: 13.5px;
  line-height: 1.5;
  color: var(--ink-3);
}
</style>
