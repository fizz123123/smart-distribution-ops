<script setup>
import { computed, inject } from 'vue'
import { RouterLink } from 'vue-router'

import StatusTag from '@/components/StatusTag.vue'
import AnalyticsDelta from '@/components/dashboard/AnalyticsDelta.vue'
import AnalyticsMetric from '@/components/dashboard/AnalyticsMetric.vue'
import AnalyticsTable from '@/components/dashboard/AnalyticsTable.vue'
import { ANALYTICS_NOTE_LABELS, RISK_LABELS, SUPPLY_LABELS } from '@/config/analytics'
import { useAuthStore } from '@/stores/auth'
import { coolingLabel, dateText, formatNumber, rangeText } from '@/utils/analyticsFormat'
import { formatMoney } from '@/utils/format'

// 檢視抽屜：缺貨的料號、供應商、降溫的客戶，點清單的箭頭看這一筆的完整資料。
// request 有值就打開：{ type: 'shortage' | 'suppliers' | 'cooling', row }，row 是清單上那一列（後端已經給齊）。
// 降溫客戶可以再點「查看交易來源」，發出 source 讓父元件開來源抽屜。
const props = defineProps({
  request: { type: Object, default: null },
  period: { type: Object, default: null },
  asOf: { type: String, default: '' },
})
defineEmits(['close', 'source'])

const unitLabelOf = inject('analyticsUnitLabel', (code) => code)
const authStore = useAuthStore()
const row = computed(() => props.request?.row)
const title = computed(
  () => row.value?.itemName ?? row.value?.customerName ?? row.value?.supplierName ?? '分析資料',
)
const codeText = computed(
  () => row.value?.itemCode ?? row.value?.customerCode ?? row.value?.supplierCode ?? '',
)

// 缺貨：庫存與補貨的數量（都是庫存基準單位）
const stockFacts = computed(() =>
  row.value?.stock
    ? [
        ['實體庫存', row.value.stock.onHandQty],
        ['已預留', row.value.stock.reservedQty],
        ['可用庫存', row.value.stock.availableQty],
        ['安全庫存', row.value.stock.safetyStockQty],
        ['平均每日出貨', row.value.stock.averageDailyShipment],
        ['建議再訂購點', row.value.stock.reorderPoint],
        ['尚待規劃', row.value.replenishment.unplannedQty],
        ['已規劃未下單', row.value.replenishment.plannedNotOrderedQty],
        ['採購在途', row.value.replenishment.inTransitQty],
      ]
    : [],
)
const risksText = computed(
  () =>
    [...(row.value?.stockRisks ?? []), ...(row.value?.supplyRisks ?? [])]
      .map((r) => RISK_LABELS[r] ?? r)
      .join('、') || '未達風險警示',
)
const qty3 = (v) => formatNumber(v, 3)
const AFFECTED_COLUMNS = [
  { key: 'document', label: '銷售訂單／客戶' },
  { key: 'deliveryDate', label: '交期', format: dateText },
  { key: 'remainingQty', label: '剩餘需求', numeric: true, format: qty3 },
  { key: 'unplannedQty', label: '尚待規劃', numeric: true, format: qty3 },
  { key: 'supplyStatus', label: '供應狀態', format: (v) => SUPPLY_LABELS[v] ?? v },
]
const PO_COLUMNS = [
  { key: 'document', label: '採購單／供應商' },
  { key: 'status', label: '狀態' },
  { key: 'expectedArrivalDate', label: '預計到貨日', format: dateText },
  { key: 'openQty', label: '未到貨數量', numeric: true, format: qty3 },
]

// 降溫：近期交易的證據（本期對前期）
const evidence = computed(() =>
  row.value?.evidence
    ? [
        {
          id: 'orderCount',
          label: '新增核准訂單數',
          money: false,
          ...row.value.evidence.orderCount,
        },
        {
          id: 'orderAmount',
          label: '新增核准接單額',
          money: true,
          ...row.value.evidence.orderAmount,
        },
        { id: 'revenue', label: '營收', money: true, ...row.value.evidence.revenue },
      ]
    : [],
)
const EVIDENCE_COLUMNS = [
  { key: 'label', label: '項目' },
  { key: 'current', label: '本期', numeric: true },
  { key: 'previous', label: '前期', numeric: true },
  { key: 'change', label: '較前期', numeric: true },
]
const amountOf = (r, key) => (r.money ? formatMoney(r[key]) : formatNumber(r[key]))
</script>

<template>
  <el-drawer
    :model-value="!!request"
    class="form-drawer"
    direction="rtl"
    size="min(960px, 100vw)"
    append-to-body
    @update:model-value="!$event && $emit('close')"
  >
    <template #header>
      <h2 class="drawer-title">
        {{ title }}<span class="mono drawer-code">{{ codeText }}</span>
      </h2>
      <p class="drawer-lead">截至 {{ dateText(asOf) }}</p>
    </template>

    <template v-if="row">
      <!-- 缺貨的料號 -->
      <template v-if="request.type === 'shortage'">
        <p class="risks">風險原因：{{ risksText }}</p>
        <dl class="ana-facts">
          <div v-for="[label, value] in stockFacts" :key="label">
            <dt>{{ label }}</dt>
            <dd>
              {{ qty3(value) }}<small>{{ unitLabelOf(row.baseUnit) }}</small>
            </dd>
          </div>
          <div>
            <dt>可支撐天數</dt>
            <dd>
              {{ formatNumber(row.stock.coverageDays, 1)
              }}<small>{{ ANALYTICS_NOTE_LABELS[row.stock.coverageNote] ?? '天' }}</small>
            </dd>
          </div>
          <div>
            <dt>平均採購週期</dt>
            <dd>
              {{ formatNumber(row.stock.averageLeadTimeDays, 1)
              }}<small>{{ ANALYTICS_NOTE_LABELS[row.stock.leadTimeNote] ?? '天' }}</small>
            </dd>
          </div>
        </dl>
        <section class="ana-following-section">
          <h3>受影響的訂單明細</h3>
          <AnalyticsTable
            :rows="row.affectedLines"
            :columns="AFFECTED_COLUMNS"
            label="受影響的訂單明細"
            row-key="salesOrderLineId"
          >
            <template #document="{ row: r }">
              <RouterLink
                v-if="authStore.hasPermission('SO_VIEW')"
                class="ana-link mono"
                :to="{ name: 'salesOrderDetail', params: { id: r.salesOrderId } }"
                >{{ r.soNumber }} #{{ r.lineNo }}</RouterLink
              >
              <span v-else class="mono">{{ r.soNumber }} #{{ r.lineNo }}</span>
              <small class="ana-sub">{{ r.customerName }}</small>
            </template>
          </AnalyticsTable>
        </section>
        <section class="ana-following-section">
          <h3>未結的採購單</h3>
          <AnalyticsTable
            :rows="row.purchaseOrders"
            :columns="PO_COLUMNS"
            label="未結的採購單"
            row-key="purchaseOrderId"
          >
            <template #document="{ row: r }">
              <RouterLink
                v-if="authStore.hasPermission('PO_VIEW')"
                class="ana-link mono"
                :to="{ name: 'purchaseOrderDetail', params: { id: r.purchaseOrderId } }"
                >{{ r.poNumber }}</RouterLink
              >
              <span v-else class="mono">{{ r.poNumber }}</span>
              <small v-if="r.supplierName" class="ana-sub">{{ r.supplierName }}</small>
            </template>
            <template #status="{ row: r }"><StatusTag map="po" :code="r.status" /></template>
          </AnalyticsTable>
        </section>
      </template>

      <!-- 供應商 -->
      <template v-else-if="request.type === 'suppliers'">
        <div class="ana-four-metrics">
          <AnalyticsMetric
            title="準時到貨率"
            :animate="false"
            :value="row.onTimeRate == null ? null : Number(row.onTimeRate) * 100"
            unit="%"
            :precision="1"
          >
            <template #foot>
              {{ row.onTimeLineCount }} / {{ row.closedLineCount }} 筆準時・{{
                ANALYTICS_NOTE_LABELS[row.onTimeNote] ?? '近六個月'
              }}
            </template>
          </AnalyticsMetric>
          <AnalyticsMetric
            title="平均採購週期"
            :animate="false"
            :value="row.averageLeadTimeDays"
            unit="天"
            :precision="1"
          />
          <AnalyticsMetric
            title="收貨異常率"
            :animate="false"
            :value="row.exceptionRate == null ? null : Number(row.exceptionRate) * 100"
            unit="%"
            :precision="1"
          >
            <template #foot>
              {{ row.exceptionLineCount }} / {{ row.receiptLineCount }} 筆收貨明細有異常
            </template>
          </AnalyticsMetric>
          <AnalyticsMetric
            title="逾期採購單"
            :animate="false"
            :value="row.overduePurchaseOrderCount"
            unit="張"
            :tone="row.overduePurchaseOrderCount > 0 ? 'negative' : ''"
          />
        </div>
        <p class="ana-footnote">
          準時率用最近六個月結束的採購明細計算，短收結案視為未準時；平均採購週期僅計算已收齊的明細。
        </p>
        <RouterLink
          v-if="authStore.hasPermission('SUPPLIER_VIEW')"
          class="ana-link"
          :to="{ name: 'supplierDetail', params: { id: row.supplierId } }"
          >前往供應商資料</RouterLink
        >
      </template>

      <!-- 交易降溫的客戶 -->
      <template v-else-if="request.type === 'cooling'">
        <dl class="ana-facts">
          <div>
            <dt>風險等級</dt>
            <dd
              class="plain"
              :class="{
                'ana-negative': row.level === 'HIGH',
                'ana-warning': row.level === 'MEDIUM',
              }"
            >
              {{ coolingLabel(row) }}
            </dd>
          </div>
          <div>
            <dt>最後交易日</dt>
            <dd>{{ dateText(row.lastTradeDate) }}</dd>
          </div>
          <div>
            <dt>距上次交易</dt>
            <dd>
              {{ row.lastTradeDate ? formatNumber(row.daysSinceLastTrade) : '—' }}<small>天</small>
            </dd>
          </div>
          <div>
            <dt>平均交易週期</dt>
            <dd>{{ formatNumber(row.averageCycleDays, 1) }}<small>天</small></dd>
          </div>
          <div>
            <dt>週期倍數</dt>
            <dd>{{ formatNumber(row.cycleRatio, 2) }}<small>倍</small></dd>
          </div>
          <div>
            <dt>交易日數</dt>
            <dd>
              {{ row.tradeDayCount }}<small>日 {{ ANALYTICS_NOTE_LABELS[row.note] }}</small>
            </dd>
          </div>
        </dl>
        <section class="ana-following-section">
          <h3>近期交易紀錄</h3>
          <p class="ana-footnote period-note">
            本期 {{ rangeText(period) }}／前期 {{ dateText(period?.previousFrom) }}～{{
              dateText(period?.previousTo)
            }}
          </p>
          <AnalyticsTable :rows="evidence" :columns="EVIDENCE_COLUMNS" label="近期交易紀錄">
            <template #current="{ row: r }"
              ><span class="mono">{{ amountOf(r, 'current') }}</span></template
            >
            <template #previous="{ row: r }"
              ><span class="mono">{{ amountOf(r, 'previous') }}</span></template
            >
            <template #change="{ row: r }"><AnalyticsDelta :metric="r" compact /></template>
          </AnalyticsTable>
          <p class="ana-footnote">
            目前缺料明細 {{ row.evidence.shortageLineCount }} 筆・本期核准取消
            {{ row.evidence.cancellationCount }} 張・本期延遲出貨
            {{ row.evidence.lateShipmentLineCount }} 筆。以上僅供參考，不影響風險等級。
          </p>
          <button
            type="button"
            class="ana-link source-link"
            @click="
              $emit('source', {
                kind: 'revenue',
                context: row.customerName,
                filters: { customerId: row.customerId },
              })
            "
          >
            查看交易來源
          </button>
        </section>
      </template>
    </template>
  </el-drawer>
</template>

<style scoped>
.drawer-title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.drawer-code {
  margin-left: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.drawer-lead {
  margin-top: 6px;
  font-size: 14px;
  color: var(--ink-3);
}

.risks {
  font-size: 15px;
  font-weight: 600;
  color: var(--danger);
}

/* 等級是文字，不用等寬字 */
.ana-facts dd.plain {
  font-family: var(--font-sans);
}

.period-note {
  margin: 0 0 8px;
}

.source-link {
  margin-top: 10px;
}
</style>
