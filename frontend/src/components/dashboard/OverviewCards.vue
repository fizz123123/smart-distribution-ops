<script setup>
import ComparisonCard from '@/components/dashboard/ComparisonCard.vue'
import ShareCard from '@/components/dashboard/ShareCard.vue'
import { formatMoney } from '@/utils/format'

// 營運總覽的六張卡（06 號「營運總覽」、D-086）。cards 是後端 OverviewAnalysisResponse.cards：
// 營收、淨接單隨期間改變；未出貨、缺料影響、交易降溫、逾期應收都是今天的狀態。
// 前五張是未稅 TWD，逾期應收是含稅，標題旁都標清楚，避免被拿來相加。
// 圓環只畫「全部」與「其中」兩個後端數字，剩下的部分不另外算成數字顯示。
// 每張卡的「明細」按鈕會發出 navigate，帶對應的分頁籤代號；tabs 是這位使用者看得到的分頁籤，
// 看不到的那一張就不顯示按鈕。
const props = defineProps({
  cards: { type: Object, required: true },
  tabs: { type: Array, default: () => [] }, // 看得到的分頁籤代號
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

    <ShareCard
      title="已接單未出貨"
      :actionable="can('backlog')"
      @open="$emit('navigate', 'backlog')"
      scope="未稅・截至今日"
      :amount="cards.backlog.amount"
      :format="formatMoney"
      :total="cards.backlog.amount"
      :part="cards.backlog.overdueAmount"
      part-color="--danger"
      :legend="[
        { color: '--danger', text: `其中逾交期 ${formatMoney(cards.backlog.overdueAmount)}` },
      ]"
    />

    <!-- 缺料影響是未出貨的一部分（缺料待處理＋採購延遲風險），整圈用未出貨總額 -->
    <ShareCard
      title="缺料影響"
      :actionable="can('shortage')"
      @open="$emit('navigate', 'shortage')"
      scope="未稅・截至今日"
      :amount="cards.shortageImpact.amount"
      :format="formatMoney"
      :total="cards.backlog.amount"
      :part="cards.shortageImpact.amount"
      part-color="--warning-strong"
      :legend="[
        { color: '--warning-strong', text: `涉及 ${cards.shortageImpact.itemCount} 個料號` },
      ]"
      note="圓環總計為已接單未出貨金額"
    />

    <ShareCard
      title="交易降溫客戶"
      :actionable="can('cooling')"
      @open="$emit('navigate', 'cooling')"
      scope="截至今日"
      :value="`${cards.cooling.customerCount} 位`"
      :total="cards.cooling.customerCount"
      :part="cards.cooling.highCount"
      part-color="--danger"
      rest-color="--brand-sand"
      :center="String(cards.cooling.customerCount)"
      :legend="[
        { color: '--danger', text: `其中高風險 ${cards.cooling.highCount} 位` },
        { color: '--brand-sand', text: '其餘為中風險' },
      ]"
    />

    <ShareCard
      title="逾期應收"
      :actionable="can('receivable')"
      @open="$emit('navigate', 'receivable')"
      scope="含稅・截至今日"
      :amount="cards.overdueReceivables.outstandingAmount"
      :format="formatMoney"
      :total="cards.overdueReceivables.count"
      :part="cards.overdueReceivables.unconfirmedCount"
      part-color="--ink-muted"
      rest-color="--danger"
      :center="String(cards.overdueReceivables.count)"
      :legend="[
        { color: '--danger', text: `共 ${cards.overdueReceivables.count} 筆逾期` },
        {
          color: '--ink-muted',
          text: `其中未確認 ${cards.overdueReceivables.unconfirmedCount} 筆`,
        },
      ]"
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
