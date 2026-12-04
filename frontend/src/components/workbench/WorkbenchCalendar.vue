<script setup>
import { computed, nextTick, ref } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import { addDays, dateLabel, dateValue, monthDates, shiftMonth } from '@/config/workbench'

// 工作台右側的月曆：有事件的日子標小紅點，點日期看當天事件。
// 方向鍵移動日期，Home、End 跳到週首、週末。
const props = defineProps({
  month: { type: String, required: true }, // YYYY-MM
  selected: { type: String, required: true },
  today: { type: String, required: true },
  events: { type: Array, default: () => [] },
})
const emit = defineEmits(['select', 'month'])

const calendar = ref(null)
const days = computed(() => monthDates(props.month))
const counts = computed(() => {
  const result = new Map()
  props.events.forEach((e) => result.set(e.date, (result.get(e.date) || 0) + 1))
  return result
})
const label = (date) =>
  `${date.slice(0, 4)} 年 ${dateLabel(date)}${date === props.today ? '，今天' : ''}，${counts.value.get(date) || 0} 筆事件`

async function keyboard(event, value) {
  let offset = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }[event.key]
  const weekday = (dateValue(value).getUTCDay() + 6) % 7
  if (event.key === 'Home') offset = -weekday
  if (event.key === 'End') offset = 6 - weekday
  if (offset == null) return
  event.preventDefault()
  const date = addDays(value, offset)
  emit('select', date)
  await nextTick()
  calendar.value?.querySelector(`[data-date="${date}"]`)?.focus()
}
</script>

<template>
  <section ref="calendar" class="card calendar" aria-labelledby="wb-month">
    <header class="heading">
      <h2 id="wb-month">
        <AppIcon name="cal" :size="19" />{{ Number(month.slice(0, 4)) }} 年
        {{ Number(month.slice(5)) }} 月
      </h2>
      <div class="controls">
        <button type="button" class="today-btn" @click="emit('select', today)">今天</button>
        <button type="button" aria-label="上一個月" @click="emit('month', shiftMonth(month, -1))">
          <AppIcon name="chevronLeft" :size="17" />
        </button>
        <button type="button" aria-label="下一個月" @click="emit('month', shiftMonth(month, 1))">
          <AppIcon name="chevronRight" :size="17" />
        </button>
      </div>
    </header>
    <div class="weekdays" aria-hidden="true">
      <span v-for="day in '一二三四五六日'" :key="day">{{ day }}</span>
    </div>
    <div class="grid" role="group" aria-label="選擇事件日期">
      <button
        v-for="day in days"
        :key="day"
        type="button"
        class="day"
        :class="{ outside: !day.startsWith(month) }"
        :data-date="day"
        :aria-label="label(day)"
        :aria-current="day === today ? 'date' : undefined"
        :aria-pressed="day === selected"
        :tabindex="day === selected ? 0 : -1"
        @click="emit('select', day)"
        @keydown="keyboard($event, day)"
      >
        <span>{{ Number(day.slice(8)) }}</span>
        <i v-if="counts.get(day)" class="dot" aria-hidden="true"></i>
      </button>
    </div>
  </section>
</template>

<style scoped>
.calendar {
  padding: 16px;
}

.heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 14px;
}

.heading h2 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 600;
  color: var(--accent-strong);
}

.controls {
  display: flex;
  align-items: center;
  gap: 2px;
}

.controls button {
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 28px;
  height: 32px;
  padding: 4px;
  border: 0;
  border-radius: var(--r-xs);
  background: transparent;
  color: var(--ink-2);
}

.controls .today-btn {
  padding-inline: 6px;
  font-size: 12px;
}

.controls button:hover,
.day:hover {
  background: var(--accent-soft);
}

.weekdays,
.grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 4px;
}

.weekdays {
  margin-bottom: 8px;
  font-size: 12px;
  text-align: center;
  color: var(--ink-3);
}

.day {
  position: relative;
  height: 42px;
  padding: 4px 0 12px;
  border: 1px solid transparent;
  border-radius: var(--r-sm);
  background: transparent;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink);
}

.day.outside {
  color: var(--ink-3);
}

.day[aria-current='date'] {
  border-color: var(--accent);
  font-weight: 600;
  color: var(--accent);
}

.day[aria-pressed='true'] {
  border-color: var(--accent-strong);
  background: var(--accent-strong);
  font-weight: 600;
  color: #fff;
}

.dot {
  position: absolute;
  bottom: 6px;
  left: calc(50% - 2.5px);
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--danger);
}

.day[aria-pressed='true'] .dot {
  background: #ff8580;
}

.day:focus-visible,
.controls button:focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}
</style>
