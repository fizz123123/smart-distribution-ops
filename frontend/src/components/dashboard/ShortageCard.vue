<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import VChart, { token } from '@/components/dashboard/echarts'
import { SHORTAGE_SUPPLY_STATUSES, SUPPLY_LABELS } from '@/config/analytics'
import { useCountUp } from '@/composables/useCountUp'
import { formatMoney } from '@/utils/format'

// 總覽的「缺料影響」卡：左邊圓環、右邊數字與圖例；圓環分成缺料待處理、採購延遲風險兩段，
// 右邊是影響金額、涉及的料號數與兩段的金額。
// 影響金額與料號數來自總覽（cards.shortageImpact）；兩段的金額來自接單營收分析的 backlog.bySupplyStatus
// （缺料影響就是這兩種供應狀態的未出貨金額，SupplyStatus.affectsShipment）。前端不另外算百分比。
const props = defineProps({
  impact: { type: Object, required: true }, // { amount, itemCount }
  statuses: { type: Array, default: null }, // 沒有權限或還在載入時是 null，圓環只畫一整圈
  actionable: { type: Boolean, default: false },
})
defineEmits(['open'])

// 顏色代表輕重：缺料待處理（還沒有任何著落）最急，用紅色；採購延遲風險（已下單、可能來不及）次之，用琥珀色
const STATUS_COLORS = { UNPLANNED: '--danger', PURCHASE_DELAY_RISK: '--caution' }

const shownAmount = useCountUp(() => props.impact.amount)

const parts = computed(() =>
  (props.statuses ?? [])
    .filter((s) => SHORTAGE_SUPPLY_STATUSES.includes(s.status))
    .map((s) => ({ ...s, label: SUPPLY_LABELS[s.status], color: STATUS_COLORS[s.status] })),
)

const option = computed(() => {
  const data = parts.value.some((p) => Number(p.amount) > 0)
    ? parts.value.map((p) => ({
        name: p.label,
        value: Number(p.amount),
        itemStyle: { color: token(p.color) },
      }))
    : [{ name: '缺料影響', value: 1, itemStyle: { color: token('--line') } }]
  return {
    animationDuration: 600,
    textStyle: { fontFamily: token('--font-sans') },
    series: [
      {
        type: 'pie',
        radius: ['74%', '96%'],
        silent: true,
        label: { show: false },
        itemStyle: { borderColor: '#fff', borderWidth: 2 },
        data,
      },
    ],
  }
})
</script>

<template>
  <section class="card metric-card">
    <header class="metric-head">
      <h3>缺料影響<span class="scope">未稅・截至今日</span></h3>
      <button
        v-if="actionable"
        type="button"
        class="ana-text-btn"
        aria-label="查看缺料影響明細"
        @click="$emit('open')"
      >
        明細<AppIcon name="chevronRight" :size="15" />
      </button>
    </header>
    <div class="body">
      <VChart class="ring" :option="option" autoresize role="img" aria-label="缺料影響的組成" />
      <div class="numbers">
        <p class="value mono">{{ formatMoney(shownAmount, 0) }}</p>
        <p class="items">
          涉及 <b class="mono">{{ impact.itemCount }}</b> 個料號
        </p>
        <ul v-if="parts.length" class="legend">
          <li v-for="p in parts" :key="p.status">
            <i class="dot" :style="{ background: `var(${p.color})` }" aria-hidden="true"></i>
            <span class="label">{{ p.label }}</span>
            <span class="mono">{{ formatMoney(p.amount, 0) }}</span>
          </li>
        </ul>
      </div>
    </div>
  </section>
</template>

<style scoped>
.metric-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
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

.body {
  display: flex;
  flex: 1;
  align-items: center;
  gap: 16px;
}

/* 圓環大小 96px，和卡片的大數字、圖例同高 */
.ring {
  flex: none;
  width: 96px;
  height: 96px;
}

.value {
  font-size: 22px;
  font-weight: 700;
  color: var(--ink);
}

.numbers {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.items {
  font-size: 14.5px;
  color: var(--ink);
}

.items b {
  font-weight: 700;
}

/* 圖例排成三欄：色塊、名稱、金額；金額靠右，上下兩筆切齊，方便比大小 */
.legend {
  display: grid;
  grid-template-columns: auto auto auto;
  justify-content: start;
  align-items: center;
  gap: 4px 8px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 14.5px;
  color: var(--ink-2);
}

.legend li {
  display: contents;
}

.legend .mono {
  margin-left: 16px;
  font-weight: 600;
  text-align: right;
  color: var(--ink);
}

.dot {
  flex: none;
  width: 9px;
  height: 9px;
  border-radius: 2px;
}
</style>
