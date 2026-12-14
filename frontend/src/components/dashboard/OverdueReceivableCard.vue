<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import { useCountUp } from '@/composables/useCountUp'
import { formatMoney } from '@/utils/format'

// 總覽的「逾期應收」卡：逾期未收金額，下面三個小數字：逾期筆數、最久逾期天數、未確認筆數。
// 金額與筆數來自 cards.overdueReceivables；最久逾期來自 pending.dueReceivables：
// 後端依到期日排序，第一筆逾期的應收就是逾期最久的，直接用它的 daysPastDue。
const props = defineProps({
  receivables: { type: Object, required: true }, // { outstandingAmount, count, unconfirmedCount }
  dueList: { type: Object, default: null }, // pending.dueReceivables：{ totalCount, items }
  actionable: { type: Boolean, default: false },
})
defineEmits(['open'])

const shownAmount = useCountUp(() => props.receivables.outstandingAmount)
const longestDays = computed(
  () => props.dueList?.items.find((r) => r.dueStatus === 'OVERDUE')?.daysPastDue ?? null,
)
</script>

<template>
  <section class="card metric-card">
    <header class="metric-head">
      <h3>逾期應收<span class="scope">含稅・截至今日</span></h3>
      <button
        v-if="actionable"
        type="button"
        class="ana-text-btn"
        aria-label="查看逾期應收明細"
        @click="$emit('open')"
      >
        明細<AppIcon name="chevronRight" :size="15" />
      </button>
    </header>

    <p class="value mono">{{ formatMoney(shownAmount, 0) }}</p>

    <dl class="stats">
      <div>
        <dt>逾期筆數</dt>
        <dd>
          <b class="mono">{{ receivables.count }}</b> 筆
        </dd>
      </div>
      <div>
        <dt>最久逾期</dt>
        <dd :class="{ danger: longestDays > 0 }">
          <template v-if="longestDays !== null"
            ><b class="mono">{{ longestDays }}</b> 天</template
          >
          <template v-else>—</template>
        </dd>
      </div>
      <div>
        <dt>未確認</dt>
        <dd>
          <b class="mono">{{ receivables.unconfirmedCount }}</b> 筆
        </dd>
      </div>
    </dl>
  </section>
</template>

<style scoped>
.metric-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 16px 18px;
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

.value {
  font-size: 22px;
  font-weight: 700;
  color: var(--ink);
}

/* 三個小數字平分寬度，中間用細線隔開 */
.stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  margin: auto 0 0;
  padding-top: 10px;
}

.stats > div {
  padding: 2px 12px;
  text-align: center;
}

.stats > div + div {
  border-left: 1px solid var(--line);
}

.stats dt {
  font-size: 13.5px;
  color: var(--ink-3);
}

.stats dd {
  margin: 2px 0 0;
  font-size: 14.5px;
  color: var(--ink-2);
}

.stats dd b {
  margin-right: 2px;
  font-size: 19px;
  font-weight: 700;
  color: var(--ink);
}

.stats dd.danger,
.stats dd.danger b {
  color: var(--danger);
}
</style>
