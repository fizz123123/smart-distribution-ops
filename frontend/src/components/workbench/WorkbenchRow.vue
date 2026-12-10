<script setup>
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import { dateValue } from '@/config/workbench'

// 工作台的一列。一般列：左邊是要做什麼與單號、對象，右邊是狀態與日期；
// event 時是右側近期事項的事件：事件類型、狀態、單號與對象。逾期的整列淡紅。
// compact 時是右側的近期清單：左邊單號與對象，右邊狀態與日期，左右貼齊卡片標題。
// dated 時是倉管的近期到貨與出貨：左邊大日期與星期，右邊種類標籤、單號、對象與狀態。
// order 時是業務的訂單進度：單號與交期、客戶，下面是出貨狀態與最需要注意的供應狀態。
defineProps({
  item: { type: Object, required: true },
  event: { type: Boolean, default: false },
  compact: { type: Boolean, default: false },
  dated: { type: Boolean, default: false },
  order: { type: Boolean, default: false },
})

const dayOf = (date) => (date ? String(Number(date.slice(8))).padStart(2, '0') : '—')
const weekdayOf = (date) => {
  const d = dateValue(date)
  return d ? `週${'日一二三四五六'[d.getUTCDay()]}` : ''
}

const shortDate = (date) => (date ? date.slice(5).replace('-', '/') : '未排定')
</script>

<template>
  <component
    :is="item.to ? RouterLink : 'div'"
    :to="item.to || undefined"
    class="row"
    :class="{
      overdue: item.overdue,
      'is-event': event,
      'is-compact': compact,
      'is-dated': dated,
      'is-order': order,
    }"
    :aria-label="item.to ? `開啟 ${item.code}：${item.title}` : undefined"
  >
    <span v-if="event" class="copy">
      <span class="event-meta">
        <span class="event-type">{{ item.dateKind }}</span>
        <span class="status">{{ item.status }}</span>
      </span>
      <strong class="code">{{ item.code }}</strong>
      <span class="party">{{ item.party || '—' }}</span>
    </span>
    <template v-else-if="order">
      <span class="copy">
        <span class="order-head">
          <strong class="code">{{ item.code }}</strong>
          <span class="mono order-date">{{ item.dateKind }} {{ shortDate(item.date) }}</span>
        </span>
        <span class="party">{{ item.party || '—' }}</span>
        <span class="order-state">
          <span class="ship">{{ item.status }}</span>
          <span v-if="item.supply" class="supply" :class="item.supplyTone">{{ item.supply }}</span>
        </span>
      </span>
    </template>
    <template v-else-if="dated">
      <span class="date-block">
        <strong class="mono">{{ dayOf(item.date) }}</strong>
        <small>{{ weekdayOf(item.date) }}</small>
      </span>
      <span class="copy">
        <span class="dated-head">
          <span class="kind" :class="item.kindTone ?? (item.dateKind === '出貨' ? 'out' : 'in')">{{
            item.kindLabel ?? item.dateKind
          }}</span>
          <span class="status">{{ item.stateLabel ?? item.status }}</span>
        </span>
        <strong class="code">{{ item.code }}</strong>
        <span class="party"
          >{{ item.party || '—'
          }}<template v-if="item.amountText">・{{ item.amountText }}</template></span
        >
      </span>
    </template>
    <template v-else-if="compact">
      <span class="copy">
        <strong class="code">{{ item.code }}</strong>
        <span class="party">{{ item.party || '—' }}</span>
      </span>
      <span class="side">
        <span class="status">{{ item.status }}</span>
        <span class="mono">{{ item.dateKind }} {{ shortDate(item.date) }}</span>
      </span>
    </template>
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

/* 右側近期事項的事件 */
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
  padding: 1px 6px;
  border: 1px solid var(--line);
  border-radius: 4px;
  font-size: 12px;
  color: var(--ink-2);
}

.is-event .code {
  display: block;
  font-size: 15px;
  line-height: 1.5;
}

/* 右側追蹤事項的字放大一級，和左邊待辦事項一樣好讀 */
:is(.is-event, .is-compact, .is-order) .status,
:is(.is-compact) .side {
  font-size: 13px;
}

.party {
  display: block;
  margin-top: 2px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--ink-3);
}

/* 右側近期清單：不縮排，左右貼齊卡片標題；箭頭垂直置中 */
.is-compact {
  gap: 10px;
  min-height: 0;
  padding: 10px 0;
  border-radius: 0;
}

.is-compact .code {
  display: block;
  font-size: 15px;
  line-height: 1.5;
}

/* 倉管近期到貨與出貨：淡色小框，左邊大日期 */
.is-dated {
  gap: 12px;
  min-height: 0;
  padding: 10px 12px 10px 8px;
  border-radius: var(--r-md);
  background: var(--subtle);
}

a.is-dated:hover {
  background: var(--accent-soft);
}

.date-block {
  display: flex;
  flex: none;
  flex-direction: column;
  align-items: center;
  width: 44px;
  line-height: 1.2;
}

.date-block strong {
  font-size: 22px;
  font-weight: 700;
  color: var(--accent-strong);
}

.date-block small {
  margin-top: 2px;
  font-size: 11px;
  color: var(--ink-3);
}

.overdue .date-block strong {
  color: var(--danger);
}

.dated-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 2px;
}

.kind {
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 600;
}

.kind.in {
  background: var(--accent-soft);
  color: var(--accent);
}

.kind.bad {
  background: var(--danger-soft);
  color: var(--danger);
}

.kind.warn {
  background: var(--warning-soft);
  color: var(--warning);
}

.kind.out {
  background: var(--success-soft);
  color: var(--success);
}

.is-dated .code {
  display: block;
  font-size: 14px;
  line-height: 1.5;
}

/* 業務的訂單進度：左右貼齊卡片標題，第三行是出貨狀態與供應狀態 */
.is-order {
  gap: 10px;
  min-height: 0;
  padding: 10px 0;
  border-radius: 0;
}

.order-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.is-order .code {
  font-size: 15px;
  line-height: 1.5;
}

.order-date {
  flex: none;
  font-size: 13px;
  color: var(--ink-3);
}

/* 逾期只把交期改紅色，不加底色（這張卡的列不縮排，底色會貼著文字） */
.is-order.overdue,
a.is-order.overdue:hover {
  background: none;
}

.overdue .order-date {
  font-weight: 600;
  color: var(--danger);
}

.order-state {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin-top: 4px;
  font-size: 13px;
  font-weight: 600;
}

.ship {
  color: var(--accent-strong);
}

.supply {
  color: var(--ink-2);
}

.supply.bad {
  color: var(--danger);
}

.supply.good {
  color: var(--success);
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
