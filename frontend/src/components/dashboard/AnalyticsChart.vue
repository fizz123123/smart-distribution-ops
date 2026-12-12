<script setup>
import { computed } from 'vue'

import VChart from '@/components/dashboard/echarts'
import { chartDescription } from '@/utils/analyticsFormat'

// 分析用的圖表：option 由 chartOptions.js 產生。沒有資料時顯示提示，不畫空的座標軸。
// label 是圖表名稱，連同每個系列的數字一起給螢幕閱讀器念。
const props = defineProps({
  option: { type: Object, default: null },
  label: { type: String, required: true },
  empty: { type: Boolean, default: false },
  height: { type: Number, default: 300 }, // 圖表高度（px）
})

const description = computed(() => chartDescription(props.option, props.label, props.empty))
</script>

<template>
  <div class="chart-box" :style="{ height: `${height}px` }">
    <p v-if="empty || !option" class="chart-empty">目前沒有可顯示的圖表資料</p>
    <VChart
      v-else
      class="chart"
      :option="option"
      :update-options="{ notMerge: true }"
      autoresize
      role="img"
      :aria-label="description"
    />
  </div>
</template>

<style scoped>
.chart-box {
  position: relative;
}

.chart {
  width: 100%;
  height: 100%;
}

.chart-empty {
  display: grid;
  place-items: center;
  height: 100%;
  border-radius: var(--r-md);
  background: var(--subtle);
  font-size: 14px;
  color: var(--ink-3);
}
</style>
