<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'

// 總覽的「交易降溫客戶」卡：需追蹤的客戶數，下面兩個標籤寫高風險、中風險各幾位。
// 後端給總數（高風險＋中風險，OverviewAnalysisResponse.CoolingCard）與高風險數；
// 中風險 = 總數 − 高風險（後端定義總數就是這兩種相加）。
const props = defineProps({
  cooling: { type: Object, required: true }, // { customerCount, highCount }
  actionable: { type: Boolean, default: false },
})
defineEmits(['open'])

const mediumCount = computed(() => props.cooling.customerCount - props.cooling.highCount)
</script>

<template>
  <section class="card metric-card">
    <header class="metric-head">
      <h3>交易降溫客戶<span class="scope">截至今日</span></h3>
      <button
        v-if="actionable"
        type="button"
        class="ana-text-btn"
        aria-label="查看交易降溫客戶明細"
        @click="$emit('open')"
      >
        明細<AppIcon name="chevronRight" :size="15" />
      </button>
    </header>

    <p class="value">
      <span class="mono">{{ cooling.customerCount }}</span
      ><span class="unit">位</span>
    </p>
    <p class="caption">依交易週期判斷需追蹤的客戶</p>

    <!-- 有人才上色：高風險紅、中風險琥珀；0 位維持灰色 -->
    <div class="levels">
      <span class="level" :class="{ high: cooling.highCount > 0 }">
        高風險 <b class="mono">{{ cooling.highCount }}</b> 位
      </span>
      <span class="level" :class="{ medium: mediumCount > 0 }">
        中風險 <b class="mono">{{ mediumCount }}</b> 位
      </span>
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

.value .mono {
  font-size: 22px;
  font-weight: 700;
  color: var(--ink);
}

.unit {
  margin-left: 6px;
  font-size: 15px;
  color: var(--ink-2);
}

.caption {
  font-size: 13.5px;
  color: var(--ink-3);
}

.levels {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: auto;
  padding-top: 10px;
}

.level {
  padding: 6px 14px;
  border-radius: var(--r-md);
  background: var(--subtle);
  font-size: 14.5px;
  font-weight: 600;
  color: var(--ink-2);
}

.level b {
  margin: 0 2px;
}

.level.high {
  background: var(--danger-soft);
  color: var(--danger);
}

.level.medium {
  background: var(--warning-soft);
  color: var(--warning);
}
</style>
