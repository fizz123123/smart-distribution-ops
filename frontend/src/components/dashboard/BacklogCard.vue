<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import { useCountUp } from '@/composables/useCountUp'
import { formatMoney } from '@/utils/format'

// 總覽的「已接單未出貨」卡：總額、其中逾交期，下面一條長條，把未出貨依供應狀態分成四類，由急到不急：
// 缺料影響（缺料待處理＋採購延遲風險，同後端 SupplyStatus.affectsShipment，和「缺料影響」卡的金額相同）、
// 已規劃未下單（採購單還沒核准）、採購在途（部分到貨＋採購在途）、已備齊。
// 總額與逾交期來自總覽（cards.backlog）；各狀態的金額來自接單營收分析的 backlog.bySupplyStatus，
// 每一類是它包含的狀態金額相加。四類固定列出，沒有金額也顯示 0，位置每次都一樣。
const props = defineProps({
  backlog: { type: Object, required: true }, // { amount, overdueAmount }
  statuses: { type: Array, default: null }, // [{ status, lineCount, amount }]；沒有權限或還在載入時是 null
  actionable: { type: Boolean, default: false },
})
defineEmits(['open'])

const GROUPS = [
  {
    key: 'shortage',
    label: '缺料影響',
    color: '--danger',
    statuses: ['UNPLANNED', 'PURCHASE_DELAY_RISK'],
  },
  { key: 'planned', label: '已規劃未下單', color: '--caution', statuses: ['PLANNED_NOT_ORDERED'] },
  {
    key: 'transit',
    label: '採購在途',
    color: '--brand-ocean',
    statuses: ['PARTIALLY_RECEIVED', 'IN_TRANSIT'],
  },
  { key: 'ready', label: '已備齊', color: '--brand-teal', statuses: ['READY'] },
]

const shownAmount = useCountUp(() => props.backlog.amount)
const groups = computed(() =>
  props.statuses
    ? GROUPS.map((g) => ({
        ...g,
        amount: props.statuses
          .filter((s) => g.statuses.includes(s.status))
          .reduce((sum, s) => sum + Number(s.amount), 0),
      }))
    : [],
)
</script>

<template>
  <section class="card metric-card">
    <header class="metric-head">
      <h3>已接單未出貨<span class="scope">未稅・截至今日</span></h3>
      <button
        v-if="actionable"
        type="button"
        class="ana-text-btn"
        aria-label="查看已接單未出貨明細"
        @click="$emit('open')"
      >
        明細<AppIcon name="chevronRight" :size="15" />
      </button>
    </header>

    <p class="value mono">{{ formatMoney(shownAmount, 0) }}</p>
    <p class="overdue" :class="{ none: !(Number(backlog.overdueAmount) > 0) }">
      <template v-if="Number(backlog.overdueAmount) > 0">
        其中逾交期 <span class="mono">{{ formatMoney(backlog.overdueAmount, 0) }}</span>
      </template>
      <template v-else>目前無逾交期</template>
    </p>

    <div v-if="groups.length" class="supply">
      <div
        class="bar"
        role="img"
        :aria-label="groups.map((g) => `${g.label} ${formatMoney(g.amount, 0)}`).join('，')"
      >
        <template v-for="g in groups" :key="g.key">
          <span
            v-if="g.amount > 0"
            class="segment"
            :style="{ flexGrow: g.amount, background: `var(${g.color})` }"
            :title="`${g.label} ${formatMoney(g.amount, 0)}`"
          ></span>
        </template>
      </div>
      <ul class="legend">
        <li v-for="g in groups" :key="g.key">
          <i class="dot" :style="{ background: `var(${g.color})` }" aria-hidden="true"></i>
          <span>{{ g.label }}</span>
          <span class="mono">{{ formatMoney(g.amount, 0) }}</span>
        </li>
      </ul>
    </div>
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

.overdue {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--ink-2);
}

.overdue .mono {
  margin-left: 4px;
  color: var(--danger);
}

.overdue.none {
  font-weight: 400;
  color: var(--ink-3);
}

/* 四類的長條與圖例 */
.supply {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: auto;
  padding-top: 8px;
}

.bar {
  display: flex;
  gap: 2px;
  height: 12px;
  overflow: hidden;
  border-radius: var(--r-sm);
  background: var(--line);
}

.segment {
  flex-basis: 0;
  min-width: 4px; /* 金額很小的一類也看得到一點 */
}

/* 圖例兩欄，每一格是色塊、名稱、金額；金額靠右 */
.legend {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 3px 20px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 14px;
  color: var(--ink-2);
}

.legend li {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  white-space: nowrap;
}

.legend .mono {
  margin-left: auto;
  font-weight: 600;
  color: var(--ink);
}

.dot {
  flex: none;
  width: 9px;
  height: 9px;
  border-radius: 2px;
}
</style>
