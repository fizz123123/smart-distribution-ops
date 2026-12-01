<script setup>
import { ArrowDown, Clock } from '@element-plus/icons-vue'
import { ref } from 'vue'

import StatusTag from '@/components/StatusTag.vue'
import { unitLabel } from '@/config/companyItems'
import { priceDisplayState, viewDate } from '@/utils/customerPriceDisplay'
import { formatDateTime, formatMoney } from '@/utils/format'

// 客戶料號詳情 →「價格歷程」：這個客戶料號的所有價格版本（父元件一次給一頁，順序照後端），用表格列出。
// 點［查看］會發出 select(price)，父元件用來切到這筆價格的核准紀錄。
// 分頁列由父元件放進 #pagination。
defineProps({
  prices: { type: Array, default: () => [] },
  units: { type: Array, default: () => [] },
})
const emit = defineEmits(['select'])

const expanded = ref(true)
</script>
<template>
  <section class="card price-history" aria-label="價格歷程">
    <div class="history-head">
      <button
        type="button"
        class="history-toggle"
        :aria-expanded="expanded"
        aria-controls="price-history-body"
        @click="expanded = !expanded"
      >
        <el-icon><Clock /></el-icon>
        <h3>價格歷程</h3>
        <el-icon :class="{ collapsed: !expanded }"><ArrowDown /></el-icon>
      </button>
      <div v-if="expanded" class="history-tools">
        <slot name="pagination" />
      </div>
    </div>
    <div v-if="expanded" id="price-history-body">
      <p v-if="!prices.length" class="empty">目前這一頁沒有價格紀錄</p>
      <div v-else class="history-table-wrap">
        <table class="table detail-data-table">
          <thead>
            <tr>
              <th>計價單位</th>
              <th>未稅單價</th>
              <th>狀態</th>
              <th>建立／送覆核</th>
              <th>覆核</th>
              <th>生效日</th>
              <th>截止日</th>
              <th>撤銷</th>
              <th>備註</th>
              <th>核准紀錄</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="p in prices" :key="p.id">
              <td>{{ unitLabel(units, p.pricingUnit) }}</td>
              <td class="amount">{{ formatMoney(p.unitPriceExcludingTax) }}</td>
              <td><StatusTag v-bind="priceDisplayState(p)" /></td>
              <td>{{ formatDateTime(p.createdAt) }}</td>
              <td>{{ formatDateTime(p.reviewedAt) }}</td>
              <td>{{ p.effectiveFrom || '核准當天' }}</td>
              <td>{{ p.effectiveTo || '不限期' }}</td>
              <td>{{ formatDateTime(p.revokedAt) }}</td>
              <td>{{ p.revokeReason || '—' }}</td>
              <td>
                <button class="record-link" type="button" @click="emit('select', p)">查看</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="footnote">
        資料檢視日：{{ viewDate().replaceAll('-', '/') }} ｜ 金額為新臺幣，未稅
      </p>
    </div>
  </section>
</template>
<style scoped>
.price-history {
  min-width: 0;
  padding: 10px 20px 14px;
}

.history-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 40px;
}

/* 標題整個可以點，收合或展開價格歷程 */
.history-toggle {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
  border: 0;
  background: none;
  color: var(--ink);
}

.history-toggle > .el-icon {
  flex: none;
  font-size: 16px;
}

.history-toggle > .el-icon:first-child {
  color: var(--accent);
}

.history-toggle > .el-icon:last-child {
  transform: rotate(180deg);
}

.history-toggle > .el-icon.collapsed {
  transform: none;
}

h3 {
  font-size: 17px;
  font-weight: 700;
}

.history-tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  min-width: 0;
  max-width: 100%;
  margin-left: auto;
}

.history-table-wrap {
  max-height: 480px;
  overflow: auto;
}

.table {
  min-width: 1150px;
}

.table th {
  white-space: nowrap;
}

.table td {
  font-variant-numeric: tabular-nums;
}

.amount {
  text-align: right;
}

.record-link {
  padding: 0;
  border: 0;
  background: none;
  font-weight: 600;
  color: var(--accent);
}

.record-link:hover {
  text-decoration: underline;
}

.footnote {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--ink-3);
}

.empty {
  padding: 40px 16px;
  text-align: center;
  color: var(--ink-3);
}

@media (max-width: 700px) {
  .history-tools {
    justify-content: space-between;
    width: 100%;
  }
}
</style>
