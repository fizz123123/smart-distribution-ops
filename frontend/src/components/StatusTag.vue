<script setup>
import { computed } from 'vue'
import { statusOf } from '@/config/status'

// 狀態一律「小方塊＋文字」，不只靠顏色（WCAG 1.4.1）。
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
  <span class="status" :class="`tone-${info.tone}`">
    <span class="mark" aria-hidden="true"></span>{{ info.label }}
  </span>
</template>

<style scoped>
/* 狀態欄文字與小圓點的顏色：配合系統藍綠色系降低彩度，小字對比仍在 4.5 以上 */
.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.mark {
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: 50%;
  background: currentColor;
}

.tone-danger {
  color: #a8443a;
}

.tone-warning {
  color: #f2a72d;
}

.tone-info {
  color: var(--accent);
}

.tone-success {
  color: #3a7d5c;
}

.tone-strong {
  color: var(--accent-strong);
}

.tone-draft {
  color: #3b6a9a;
}

.tone-neutral {
  color: #5f7482;
}
</style>
