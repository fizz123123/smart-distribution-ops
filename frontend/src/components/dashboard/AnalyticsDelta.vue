<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import { ANALYTICS_NOTE_LABELS } from '@/config/analytics'
import { deltaTone, formatNumber, formatPercent } from '@/utils/analyticsFormat'

// 「較前期」的變化：箭頭、變化額、變化率。metric 是後端的 MetricComparison（change、changeRate、note）。
// 前期是 0 時後端不給變化率，顯示「無比較基準」，不顯示成 0%。
// adverse：這個指標增加是壞事（例如取消額），顏色反過來。
const props = defineProps({
  metric: { type: Object, default: null },
  adverse: { type: Boolean, default: false },
  compact: { type: Boolean, default: false }, // 表格裡用：不顯示「增加／減少」文字
})

const change = computed(() => props.metric?.change)
const tone = computed(() => deltaTone(change.value, props.adverse))
const icon = computed(() => {
  if (change.value == null) return ''
  if (Number(change.value) > 0) return 'arrowUp'
  return Number(change.value) < 0 ? 'arrowDown' : 'minus'
})
const word = computed(() => {
  if (Number(change.value) > 0) return '增加'
  return Number(change.value) < 0 ? '減少' : '持平'
})
</script>

<template>
  <span class="delta" :class="tone" :title="ANALYTICS_NOTE_LABELS[metric?.note]">
    <template v-if="change != null">
      <AppIcon :name="icon" :size="14" />
      <span v-if="!compact">{{ word }}</span>
      <span class="mono">{{ Number(change) > 0 ? '+' : '' }}{{ formatNumber(change, 1) }}</span>
      <span v-if="metric?.changeRate != null" class="mono"
        >({{ Number(metric.changeRate) > 0 ? '+' : ''
        }}{{ formatPercent(metric.changeRate) }})</span
      >
      <span v-else class="no-base">無比較基準</span>
    </template>
    <template v-else>—</template>
  </span>
</template>

<style scoped>
.delta {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-3);
}

.delta.positive {
  color: var(--success);
}

.delta.negative {
  color: var(--danger);
}

.no-base {
  font-weight: 400;
  color: var(--ink-3);
}
</style>
