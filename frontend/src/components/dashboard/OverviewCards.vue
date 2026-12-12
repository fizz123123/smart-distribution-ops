<script setup>
import BacklogCard from '@/components/dashboard/BacklogCard.vue'
import ComparisonCard from '@/components/dashboard/ComparisonCard.vue'
import CoolingCard from '@/components/dashboard/CoolingCard.vue'
import OverdueReceivableCard from '@/components/dashboard/OverdueReceivableCard.vue'
import ShortageCard from '@/components/dashboard/ShortageCard.vue'

// 營運總覽的六張卡（06 號「營運總覽」、D-086）。cards 是後端 OverviewAnalysisResponse.cards：
// 營收、淨接單隨期間改變；未出貨、缺料影響、交易降溫、逾期應收都是今天的狀態。
// 前五張是未稅 TWD，逾期應收是含稅，標題旁都標清楚，避免被拿來相加。
// 小卡只秀重點（金額不顯示小數），完整資料在各分析分頁；圖只放在有組成可看的卡（未出貨、缺料影響）。
// 每張卡的「明細」按鈕會發出 navigate，帶對應的分頁籤代號；tabs 是這位使用者看得到的分頁籤，
// 看不到的那一張就不顯示按鈕。
const props = defineProps({
  cards: { type: Object, required: true },
  tabs: { type: Array, default: () => [] }, // 看得到的分頁籤代號
  pending: { type: Object, default: null }, // 後端 pending（逾期應收卡用它找最久逾期天數）
  supplyStatuses: { type: Array, default: null }, // 未出貨依供應狀態拆解（接單營收分析），畫在未出貨卡的長條與缺料影響卡的圓環
})
defineEmits(['navigate'])

const can = (tab) => props.tabs.includes(tab)
</script>

<template>
  <div class="cards">
    <ComparisonCard
      title="營收"
      scope="未稅・本期"
      :metric="cards.revenue"
      :actionable="can('sales')"
      @open="$emit('navigate', 'sales')"
    />
    <ComparisonCard
      title="淨接單"
      scope="未稅・本期"
      :metric="cards.netOrderAmount"
      :actionable="can('sales')"
      @open="$emit('navigate', 'sales')"
    />

    <BacklogCard
      :backlog="cards.backlog"
      :statuses="supplyStatuses"
      :actionable="can('backlog')"
      @open="$emit('navigate', 'backlog')"
    />

    <ShortageCard
      :impact="cards.shortageImpact"
      :statuses="supplyStatuses"
      :actionable="can('shortage')"
      @open="$emit('navigate', 'shortage')"
    />

    <CoolingCard
      :cooling="cards.cooling"
      :actionable="can('cooling')"
      @open="$emit('navigate', 'cooling')"
    />

    <OverdueReceivableCard
      :receivables="cards.overdueReceivables"
      :due-list="pending?.dueReceivables ?? null"
      :actionable="can('receivable')"
      @open="$emit('navigate', 'receivable')"
    />
  </div>
</template>

<style scoped>
.cards {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--gap);
}

@media (max-width: 1100px) {
  .cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .cards {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
