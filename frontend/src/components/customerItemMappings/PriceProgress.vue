<script setup>
import { computed } from 'vue'

import { priceSteps } from '@/config/customerItemMappings'

// 價格歷史一列裡的橫向進度條：建立 → 覆核 → 生效 → 截止（或撤銷），每格下面是日期。
// 每格的狀態由 priceSteps 依後端資料決定；兩格之間的線，在後一格已完成時上色。
const props = defineProps({
  price: { type: Object, required: true },
})

const steps = computed(() => priceSteps(props.price))
</script>

<template>
  <ol class="progress" aria-label="價格進度">
    <li
      v-for="(step, i) in steps"
      :key="step.label"
      :class="[
        step.tone,
        step.current && `current is-${step.current}`,
        { reached: ['done', 'danger'].includes(steps[i + 1]?.tone) },
      ]"
      :aria-current="step.current ? 'step' : undefined"
    >
      <span class="dot" aria-hidden="true"></span>
      <span class="label">{{ step.label }}</span>
      <span class="date mono">{{ step.date }}</span>
    </li>
  </ol>
</template>

<style scoped>
.progress {
  display: grid;
  grid-template-columns: repeat(4, minmax(88px, 1fr));
  margin: 0;
  padding: 0;
  list-style: none;
}

/* 點在左上，線從點往右接到下一格的點 */
li {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 18px 8px 0 0;
  line-height: 1.35;
}

li:not(:last-child)::before {
  content: '';
  position: absolute;
  top: 5px;
  left: 12px;
  right: 0;
  height: 2px;
  background: var(--line);
}

li.reached::before {
  background: var(--accent);
}

.dot {
  position: absolute;
  top: 0;
  left: 0;
  width: 12px;
  height: 12px;
  border: 2px solid var(--ink-muted);
  border-radius: 50%;
  background: var(--card);
}

.done .dot {
  border-color: var(--accent);
  background: var(--accent);
}

.danger .dot {
  border-color: var(--danger);
  background: var(--danger);
}

.muted .dot {
  border-color: var(--ink-muted);
  background: var(--ink-muted);
}

.label {
  font-size: 12px;
  font-weight: 600;
  color: var(--ink-2);
}

.danger .label {
  color: var(--danger);
}

.date {
  font-size: 12px;
  color: var(--ink-3);
  white-space: nowrap;
}

.todo .label,
.muted .label {
  color: var(--ink-3);
}

/* 最新狀態那一格：點放大加光暈、文字加粗，顏色跟狀態標籤一樣 */
.current {
  --step-color: var(--ink-2);
  --step-soft: var(--line);
}

.current.is-success {
  --step-color: var(--success);
  --step-soft: var(--success-soft);
}

.current.is-warning {
  --step-color: var(--warning-strong);
  --step-soft: var(--warning-soft);
}

.current.is-danger {
  --step-color: var(--danger);
  --step-soft: var(--danger-soft);
}

.current .dot {
  top: -2px;
  left: -2px;
  width: 16px;
  height: 16px;
  border-color: var(--step-color);
  background: var(--step-color);
  box-shadow: 0 0 0 4px var(--step-soft);
}

.current .label {
  font-size: 12.5px;
  font-weight: 700;
  color: var(--step-color);
}

.current .date {
  font-weight: 600;
  color: var(--step-color);
}
</style>
