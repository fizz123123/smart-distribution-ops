<script setup>
import { computed } from 'vue'
import { statusOf } from '@/config/status'

// 狀態一律用「淡色底的小圓角標籤＋文字」：文字本身就說明狀態，不只靠顏色（WCAG 1.4.1）。
// 可以給 map＋code 查對照表，也可以直接給 label＋tone。
const props = defineProps({
  map: { type: String, default: '' },
  code: { type: String, default: '' },
  label: { type: String, default: '' },
  tone: { type: String, default: '' },
})

const info = computed(() => {
  if (props.label) return { label: props.label, tone: props.tone || 'neutral' }
  return statusOf(props.map, props.code)
})
</script>

<template>
  <span class="status" :class="`tone-${info.tone}`">{{ info.label }}</span>
</template>

<style scoped>
/* 小圓角方形標籤：淡色底配同色系的深色字，底色與清單分頁籤的筆數小方塊相同（ListPage）。
   顏色配合系統的藍綠色系；紅＝退回或逾期、琥珀＝待處理、綠＝啟用或核准、藍＝進行中、深藍＝已結案 */
.status {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: var(--r-xs);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
  white-space: nowrap;
}

.tone-danger {
  background: var(--danger-soft);
  color: var(--danger);
}

.tone-warning {
  background: var(--warning-soft);
  color: var(--warning);
}

.tone-info {
  background: var(--accent-soft);
  color: var(--accent);
}

.tone-success {
  background: var(--success-soft);
  color: var(--success);
}

.tone-strong {
  background: color-mix(in srgb, var(--accent-strong) 12%, #fff);
  color: var(--accent-strong);
}

.tone-draft {
  background: #e8eff7;
  color: #3b6a9a;
}

.tone-neutral {
  background: #eef1f3;
  color: #4e6878;
}
</style>
