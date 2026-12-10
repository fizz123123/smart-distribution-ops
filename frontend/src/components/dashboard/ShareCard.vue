<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import VChart, { token } from '@/components/dashboard/echarts'
import { useCountUp } from '@/composables/useCountUp'

// 總覽的佔比卡（未出貨、缺料影響、交易降溫、逾期應收）：左邊圓環、右邊數字與圖例。
// 整圈是 total、有色的部分是 part，兩個都是後端給的數字；圓環用 ECharts 的 gauge 畫，
// 只要把 total 設成最大值、part 設成目前值，不用在前端算出剩下的部分。
const props = defineProps({
  title: { type: String, required: true },
  scope: { type: String, default: '' }, // 例如「未稅・截至今日」
  value: { type: String, default: '' }, // 主數字，已經格式化好的文字（沒有給 amount 時顯示）
  amount: { type: [Number, String], default: null }, // 主數字的原始值；有給就跳動到這個值，用 format 轉成文字
  format: { type: Function, default: (n) => String(n) },
  total: { type: [Number, String], default: 0 },
  part: { type: [Number, String], default: 0 },
  partColor: { type: String, required: true }, // tokens.css 的變數名稱，例如 --danger
  restColor: { type: String, default: '--accent-soft' },
  center: { type: String, default: '' }, // 圓環中間的字
  legend: { type: Array, default: () => [] }, // [{ color: '--danger', text: '其中逾交期 412,000' }]
  note: { type: String, default: '' },
  actionable: { type: Boolean, default: false }, // 顯示「明細」按鈕，按了發出 open
})
defineEmits(['open'])

const shownAmount = useCountUp(() => props.amount)

const option = computed(() => {
  const total = Number(props.total)
  return {
    animationDuration: 600,
    textStyle: { fontFamily: token('--font-sans') },
    series: [
      {
        type: 'gauge',
        startAngle: 90,
        endAngle: -270,
        min: 0,
        // total 是 0 時沒有東西可以畫，給 1 讓圓環維持空的底色
        max: total > 0 ? total : 1,
        radius: '92%',
        pointer: { show: false },
        progress: { show: true, width: 11, itemStyle: { color: token(props.partColor) } },
        // total 是 0 時底色改成中性，不讓空的圓環看起來像「全部都是其餘那一類」
        axisLine: {
          lineStyle: {
            width: 11,
            color: [[1, token(total > 0 ? props.restColor : '--line')]],
          },
        },
        splitLine: { show: false },
        axisTick: { show: false },
        axisLabel: { show: false },
        title: { show: false },
        detail: {
          show: Boolean(props.center),
          offsetCenter: [0, 0],
          formatter: () => props.center,
          fontSize: 17,
          fontWeight: 700,
          color: token('--ink'),
        },
        data: [{ value: total > 0 ? Number(props.part) : 0 }],
      },
    ],
  }
})
</script>

<template>
  <section class="card metric-card">
    <header class="metric-head">
      <h3>
        {{ title }}<span v-if="scope" class="scope">{{ scope }}</span>
      </h3>
      <button
        v-if="actionable"
        type="button"
        class="ana-text-btn"
        :aria-label="`查看${title}明細`"
        @click="$emit('open')"
      >
        明細<AppIcon name="chevronRight" :size="15" />
      </button>
    </header>
    <div class="body">
      <VChart class="ring" :option="option" autoresize role="img" :aria-label="title" />
      <div class="numbers">
        <p class="value mono">{{ amount === null ? value : format(shownAmount) }}</p>
        <ul v-if="legend.length" class="legend">
          <li v-for="item in legend" :key="item.text">
            <i class="dot" :style="{ background: `var(${item.color})` }" aria-hidden="true"></i>
            {{ item.text }}
          </li>
        </ul>
        <p v-if="note" class="note">{{ note }}</p>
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
  font-size: 14px;
  font-weight: 700;
  color: var(--ink-2);
}

.scope {
  font-size: 12px;
  font-weight: 400;
  color: var(--ink-3);
}

.body {
  display: flex;
  align-items: center;
  gap: 16px;
  flex: 1;
}

.ring {
  flex: none;
  width: 96px;
  height: 96px;
}

.numbers {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.value {
  font-size: 22px;
  font-weight: 700;
  color: var(--ink);
}

.legend {
  display: grid;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 12.5px;
  color: var(--ink-2);
}

.legend li {
  display: flex;
  align-items: center;
  gap: 6px;
}

.dot {
  flex: none;
  width: 8px;
  height: 8px;
  border-radius: 2px;
}

.note {
  font-size: 12px;
  color: var(--ink-3);
}
</style>
