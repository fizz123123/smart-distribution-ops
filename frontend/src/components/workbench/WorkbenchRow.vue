<script setup>
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'

// 工作台的一列。一般列：左邊是要做什麼與單號、對象，右邊是狀態與日期；
// event 時是右側日曆的事件：事件類型、狀態、單號與對象。逾期的整列淡紅。
defineProps({
  item: { type: Object, required: true },
  event: { type: Boolean, default: false },
})

const shortDate = (date) => (date ? date.slice(5).replace('-', '/') : '未排定')
</script>

<template>
  <component
    :is="item.to ? RouterLink : 'div'"
    :to="item.to || undefined"
    class="row"
    :class="{ overdue: item.overdue, 'is-event': event }"
    :aria-label="item.to ? `開啟 ${item.code}：${item.title}` : undefined"
  >
    <span v-if="event" class="copy">
      <span class="event-meta">
        <span class="event-type">{{ item.event }}</span>
        <span class="status">{{ item.status }}</span>
      </span>
      <strong class="code">{{ item.code }}</strong>
      <span class="party">{{ item.party || '—' }}</span>
    </span>
    <template v-else>
      <span class="copy">
        <span class="title">{{ item.title }}</span>
        <span class="meta">
          <span class="code">{{ item.code }}</span>
          <span aria-hidden="true">·</span>{{ item.party || '—' }}
        </span>
      </span>
      <span class="side">
        <span class="status">
          <AppIcon v-if="item.overdue" name="alert" :size="13" />{{ item.status }}
        </span>
        <span class="mono">{{ item.dateKind }} {{ shortDate(item.date) }}</span>
      </span>
    </template>
    <AppIcon v-if="item.to" name="chevronRight" :size="14" class="arrow" />
  </component>
</template>

<style scoped>
.row {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  min-height: 56px;
  padding: 6px 8px;
  border-radius: var(--r-xs);
  color: var(--ink);
  text-decoration: none;
}

a.row:hover {
  background: var(--subtle);
}

.copy {
  flex: 1;
  min-width: 0;
}

.title {
  display: block;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
  font-size: 12px;
  color: var(--ink-3);
}

.code {
  font-weight: 600;
  color: var(--accent-strong);
  overflow-wrap: anywhere;
}

.side {
  display: flex;
  flex: none;
  flex-direction: column;
  gap: 2px;
  font-size: 12px;
  text-align: right;
  color: var(--ink-3);
}

.status {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent-strong);
}

.arrow {
  flex: none;
  color: var(--ink-3);
}

/* 逾期：淡紅底、狀態改紅色 */
.overdue {
  background: var(--danger-soft);
}

a.overdue:hover {
  background: color-mix(in srgb, var(--danger-soft), var(--danger) 8%);
}

.overdue .status,
.overdue .code {
  color: var(--danger);
}

/* 右側日曆的事件 */
.is-event {
  gap: 8px;
  min-height: 0;
  padding: 6px 4px;
  border-radius: 0;
}

.event-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 4px 8px;
  margin-bottom: 2px;
}

.event-type {
  padding: 1px 5px;
  border: 1px solid var(--line);
  border-radius: 4px;
  font-size: 11px;
  color: var(--ink-2);
}

.is-event .code {
  display: block;
  font-size: 14px;
  line-height: 1.5;
}

.party {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--ink-3);
}

@media (max-width: 700px) {
  .row:not(.is-event) {
    min-height: 64px;
    gap: 7px;
  }

  .title {
    font-size: 13px;
  }

  .side {
    max-width: 94px;
  }

  .arrow {
    display: none;
  }
}
</style>
