<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import OperationalSummaryCard from '@/components/dashboard/OperationalSummaryCard.vue'
import { SUMMARY_PERMISSIONS } from '@/config/analytics'
import { useAuthStore } from '@/stores/auth'
import { dateText, formatNumber } from '@/utils/analyticsFormat'
import { formatMoney } from '@/utils/format'

// 營運總覽六張卡下面的一排：左邊是營運摘要精簡卡，右邊是「優先關注」。
// 沒有營運摘要權限的人，左邊留白。點優先關注的項目，會請父元件切到對應的分頁籤（navigate）。
const props = defineProps({
  data: { type: Object, required: true }, // OverviewAnalysisResponse
})
const emit = defineEmits(['navigate'])

const authStore = useAuthStore()
const canSeeSummary = computed(() => SUMMARY_PERMISSIONS.some(authStore.hasPermission))
const cards = computed(() => props.data.cards)

const firstShortage = computed(() => props.data.pending.shortages.items[0])

// 優先關注：有項目時整列標紅，沒有時維持原樣
const alerts = computed(() => ({
  shortage: props.data.pending.shortages.totalCount > 0,
  cooling: props.data.pending.coolingCustomers.totalCount > 0,
  receivable: cards.value.overdueReceivables.count > 0,
}))
</script>

<template>
  <div class="featured">
    <OperationalSummaryCard v-if="canSeeSummary" />
    <div v-else aria-hidden="true"></div>

    <aside class="card priority" aria-labelledby="priority-heading">
      <div class="ana-section-heading">
        <h2 id="priority-heading">優先關注</h2>
        <span class="ana-muted note">截至 {{ dateText(data.asOf) }}</span>
      </div>
      <button
        type="button"
        class="priority-item"
        :class="{ alert: alerts.shortage }"
        @click="emit('navigate', 'shortage')"
      >
        <AppIcon name="box" class="lead-icon" />
        <span class="body">
          <span class="title">
            缺貨與履約風險 <strong>{{ data.pending.shortages.totalCount }} 個料號</strong>
          </span>
          <small>
            {{ cards.shortageImpact.itemCount }} 個料號影響履約<template
              v-if="firstShortage?.earliestDeliveryDate"
              >，最早交期 {{ firstShortage.earliestDeliveryDate }}</template
            >
          </small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <button
        type="button"
        class="priority-item"
        :class="{ alert: alerts.cooling }"
        @click="emit('navigate', 'cooling')"
      >
        <AppIcon name="user" class="lead-icon" />
        <span class="body">
          <span class="title">
            交易降溫 <strong>{{ data.pending.coolingCustomers.totalCount }} 位客戶</strong>
          </span>
          <small>高風險 {{ cards.cooling.highCount }} 位</small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <button
        type="button"
        class="priority-item"
        :class="{ alert: alerts.receivable }"
        @click="emit('navigate', 'receivable')"
      >
        <AppIcon name="clock" class="lead-icon" />
        <span class="body">
          <span class="title">
            逾期應收 <strong>{{ formatNumber(cards.overdueReceivables.count) }} 筆</strong>
          </span>
          <small>
            {{ formatMoney(cards.overdueReceivables.outstandingAmount) }} 元・其中未確認
            {{ cards.overdueReceivables.unconfirmedCount }} 筆
          </small>
        </span>
        <AppIcon name="chevronRight" :size="16" />
      </button>
      <p class="ana-footnote">點一項會切到對應的分析分頁。</p>
    </aside>
  </div>
</template>

<style scoped>
.featured {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 1fr);
  gap: var(--gap);
}

.priority {
  align-self: start;
  padding: 16px 18px;
}

.note {
  font-size: 12.5px;
}

/* 優先關注：一列一項，整列可以點 */
.priority-item {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 12px 10px;
  border: 0;
  border-top: 1px solid var(--line-soft);
  border-radius: 0;
  background: none;
  text-align: left;
  color: var(--ink-3);
}

.priority-item:hover {
  background: var(--subtle);
}

.lead-icon {
  flex: none;
  color: var(--accent);
}

.body {
  flex: 1;
  min-width: 0;
}

.title {
  display: block;
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}

.title strong {
  margin-left: 6px;
  color: var(--accent-strong);
}

.body small {
  display: block;
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--ink-3);
}

/* 有項目要處理：淡紅底，圖示與數字改紅色 */
.priority-item.alert {
  background: var(--danger-soft);
}

.priority-item.alert:hover {
  background: color-mix(in srgb, var(--danger-soft), var(--danger) 8%);
}

.priority-item.alert .lead-icon,
.priority-item.alert .title strong {
  color: var(--danger);
}

@media (max-width: 1100px) {
  .featured {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
