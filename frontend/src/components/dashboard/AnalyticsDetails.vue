<script setup>
import { computed, inject, ref } from 'vue'
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import AnalyticsChart from '@/components/dashboard/AnalyticsChart.vue'
import AnalyticsDelta from '@/components/dashboard/AnalyticsDelta.vue'
import AnalyticsMetric from '@/components/dashboard/AnalyticsMetric.vue'
import AnalyticsTable from '@/components/dashboard/AnalyticsTable.vue'
import { chartEmpty, chartOption } from '@/components/dashboard/chartOptions'
import {
  AGING_LABELS,
  ANALYTICS_NOTE_LABELS,
  RISK_LABELS,
  SHORTAGE_SUPPLY_STATUSES,
  SUPPLY_LABELS,
} from '@/config/analytics'
import { useAuthStore } from '@/stores/auth'
import {
  contributionRows,
  coolingLabel,
  dateText,
  deltaTone,
  formatNumber,
  formatPercent,
  rangeText,
} from '@/utils/analyticsFormat'
import { formatMoney } from '@/utils/format'

// 一個分析分頁籤的內容（營運總覽以外的八個）：上面最多四張數字卡，下面左邊圖表、右邊表格。
// tab 是分頁籤代號，data 是那支分析 API 的回傳；同一支資料用不同的 tab 畫出不同的重點。
// 點表格裡的箭頭：有來源單據的發出 source（開來源抽屜），其餘發出 inspect（開檢視抽屜）。
const props = defineProps({
  tab: { type: String, required: true },
  data: { type: Object, required: true },
  stretched: { type: Boolean, default: false }, // 寬螢幕時撐滿頁面剩下的高度（頁面高度由 DashboardView 固定）
})
const emit = defineEmits(['source', 'inspect'])

const unitLabelOf = inject('analyticsUnitLabel', (code) => code)
const authStore = useAuthStore()
const isContribution = computed(() => props.tab.endsWith('-contribution'))
// 欄位多的分頁籤（缺貨、供應商、降溫）圖表和表格上下排
const isWide = computed(() => ['shortage', 'suppliers', 'cooling'].includes(props.tab))
// 圖表與旁邊表格的固定高度；未出貨的供應狀態固定 6 列，拉高到剛好放得下
// 接單與營收有八列，給高一點才不用捲
const pairHeight = computed(() => ({ backlog: 340, sales: 400 })[props.tab] ?? 300)

// ---- 上方的數字卡 ----
const stats = computed(() => {
  const d = props.data
  if (props.tab === 'sales') {
    const c = d.comparison
    return [
      {
        title: '本期營收（未稅）',
        value: c.revenue.current,
        metric: c.revenue,
        foot: '依實際出貨日歸屬期間',
      },
      {
        title: '本期淨接單額（未稅）',
        value: c.netOrderAmount.current,
        metric: c.netOrderAmount,
        foot: `新增 ${formatMoney(c.newOrderAmount.current)}，取消 ${formatMoney(c.cancellationAmount.current)}`,
      },
      {
        title: '新增核准訂單',
        value: c.newOrderCount.current,
        unit: '張',
        metric: c.newOrderCount,
        foot: `平均每張 ${formatMoney(c.averageOrderAmount.current)} 元`,
      },
      {
        title: '準時交貨率',
        value:
          c.onTimeDelivery.current.rate == null
            ? null
            : Number(c.onTimeDelivery.current.rate) * 100,
        precision: 1,
        unit: '%',
        foot: `前期 ${formatPercent(c.onTimeDelivery.previous.rate)}・本期出貨 ${c.onTimeDelivery.current.shippedLineCount} 筆`,
      },
    ]
  }
  // 客戶、商品貢獻：先看整體營收變化多少，下面的圖表再看是誰造成的
  if (isContribution.value) {
    const r = d.comparison.revenue
    const direction = { positive: '增加', negative: '減少', neutral: '持平' }[deltaTone(r.change)]
    return [
      { title: '本期營收（未稅）', value: r.current, foot: rangeText(d.period) },
      {
        title: '前期營收（未稅）',
        value: r.previous,
        foot: `${d.period.previousFrom}～${d.period.previousTo}`,
      },
      {
        title: '營收變化額',
        value: r.change,
        tone: deltaTone(r.change),
        foot: `較前期${direction}`,
      },
      {
        title: '營收變化率',
        value: r.changeRate == null ? null : Number(r.changeRate) * 100,
        animate: false,
        precision: 1,
        unit: '%',
        tone: r.changeRate == null ? '' : deltaTone(r.change),
        foot: ANALYTICS_NOTE_LABELS[r.note] ?? '變化額占前期營收的比例',
      },
    ]
  }
  if (props.tab === 'backlog') {
    const b = d.backlog
    return [
      { title: '已接單未出貨', value: b.amount, foot: `${b.lineCount} 筆訂單明細・未稅` },
      {
        title: '逾交期未出貨',
        value: b.overdueAmount,
        tone: Number(b.overdueAmount) > 0 ? 'negative' : '',
        foot: `${b.overdueLineCount} 筆訂單明細・未稅`,
      },
      {
        title: '缺料影響金額',
        value: b.shortageImpactAmount,
        foot: '缺料待處理與採購延遲風險・未稅',
      },
      {
        title: '缺料影響料號',
        value: b.shortageImpactItemCount,
        unit: '個',
        foot: `${b.shortageImpactLineCount} 筆訂單明細`,
      },
    ]
  }
  if (props.tab === 'cooling') {
    // 後端一位客戶一列，這裡只是數每一種等級有幾列
    // 位數是很小的數字，不做數字跳動（animate: false）
    const active = (d.customers ?? []).filter((r) => r.active)
    const count = (test) => active.filter(test).length
    const high = count((r) => r.level === 'HIGH')
    const medium = count((r) => r.level === 'MEDIUM')
    return [
      {
        title: '高風險客戶',
        animate: false,
        value: high,
        unit: '位',
        tone: high > 0 ? 'negative' : '',
        foot: '需要優先關注',
      },
      {
        title: '中風險客戶',
        animate: false,
        value: medium,
        unit: '位',
        tone: medium > 0 ? 'warning' : '',
        foot: '追蹤交易變化',
      },
      {
        title: '未達警示',
        animate: false,
        value: count((r) => !r.level && !r.note),
        unit: '位',
        foot: '已有交易週期資料',
      },
      {
        title: '資料不足',
        animate: false,
        value: count((r) => r.note),
        unit: '位',
        foot: '交易次數不足，不評定風險等級',
      },
    ]
  }
  if (props.tab === 'receivable') {
    const s = d.summary
    return [
      {
        title: '已確認應收未收餘額',
        value: s.outstandingAmount,
        foot: '含稅・不含未經財務確認的應收',
      },
      {
        title: '即將到期',
        value: s.dueSoon.outstandingAmount,
        foot: `${s.dueSoon.count} 筆・今日起 7 日內（含未確認）`,
      },
      {
        title: '逾期應收',
        value: s.overdue.outstandingAmount,
        tone: Number(s.overdue.outstandingAmount) > 0 ? 'negative' : '',
        foot: `${s.overdue.count} 筆・其中未確認 ${s.overdue.unconfirmedCount} 筆`,
      },
      {
        title: '待財務確認',
        value: s.pendingConfirmationAmount,
        tone: Number(s.pendingConfirmationAmount) > 0 ? 'warning' : '',
        foot: `${s.pendingConfirmationCount} 筆・含稅`,
      },
    ]
  }
  return []
})

// ---- 圖表與表格 ----
const TITLES = {
  sales: '接單與營收比較',
  'customer-contribution': '客戶營收變化貢獻',
  'item-contribution': '商品營收變化貢獻',
  backlog: '未出貨供應狀態',
  shortage: '庫存覆蓋與履約風險',
  suppliers: '供應商履約表現',
  cooling: '交易週期與近期表現',
  receivable: '應收帳齡分布',
}
const NOTES = {
  sales: '金額為未稅；營收依實際出貨日，接單與取消依各自的核准日。前期為 0 時不計算變化率。',
  'customer-contribution': '列出增加與減少最多的各前三名；無變化者不列入。金額為未稅。',
  'item-contribution': '列出增加與減少最多的各前三名；無變化者不列入。金額為未稅。',
  backlog: '目前狀態，不受所選期間影響。每筆明細僅歸屬一種供應狀態。金額為未稅。',
  shortage: '圖表依清單順序顯示前 10 個料號。沒有出貨或採購紀錄時顯示「—」，不以 0 表示。',
  suppliers: '近六個月已結束的採購明細；圖表顯示前 10 家。樣本少於 3 筆時請參閱資料不足的提示。',
  cooling:
    '風險以今日為基準判斷；圖表顯示前 10 位可計算交易週期的客戶。所選期間僅影響明細中的近期交易紀錄。',
  receivable: '帳齡以未收餘額（含稅）計算，包含未經財務確認的應收。',
}
const title = computed(() => TITLES[props.tab])

// 接單與營收分頁下方的兩張近六個月趨勢圖
const TREND_CHARTS = [
  {
    id: 'trend',
    label: '接單與營收趨勢',
    note: '固定顯示近六個月，不隨所選期間變動；本月累計至今日。',
  },
  {
    id: 'composition',
    label: '接單組成',
    note: '新增與取消依各自的核准日期歸屬月份。固定近六個月。',
  },
]

// 接單與營收的比較表：一列一個指標；有 source 的可以點開來源單據
const SALES_ROWS = [
  ['revenue', '本期營收', 'revenue', true],
  ['netOrderAmount', '淨接單額', '', true],
  ['newOrderAmount', '新增核准接單額', 'newOrder', true],
  ['cancellationAmount', '核准取消額', 'cancellation', true],
  ['newOrderCount', '新增核准訂單（張）', 'newOrder', false],
  ['averageOrderAmount', '平均每張訂單金額', '', true],
  ['activeCustomerCount', '有出貨的客戶數', '', false],
  ['orderingCustomerCount', '有新增接單的客戶數', '', false],
]

// 交易降溫的等級篩選（只是從後端給的清單裡挑要看的列）
const coolingFilter = ref('all')
const COOLING_FILTERS = {
  all: () => true,
  high: (r) => r.level === 'HIGH',
  medium: (r) => r.level === 'MEDIUM',
  normal: (r) => r.active && !r.level && !r.note,
  insufficient: (r) => r.active && !!r.note,
}

const rows = computed(() => {
  const d = props.data
  if (props.tab === 'sales') {
    return SALES_ROWS.map(([key, label, source, money]) => ({
      id: key,
      label,
      source,
      money,
      ...d.comparison?.[key],
    }))
  }
  if (isContribution.value) return contributionRows(d, props.tab)
  if (props.tab === 'backlog') return d.backlog.bySupplyStatus
  if (props.tab === 'shortage') return d.items
  if (props.tab === 'suppliers') return d.suppliers
  if (props.tab === 'cooling') return d.customers.filter(COOLING_FILTERS[coolingFilter.value])
  if (props.tab === 'receivable') return d.aging
  return []
})

const moneyCol = (key, label) => ({ key, label, numeric: true, format: formatMoney })
const countCol = (key, label) => ({ key, label, numeric: true, format: (v) => formatNumber(v) })
const columns = computed(() => {
  if (props.tab === 'sales') {
    return [
      { key: 'label', label: '項目' },
      { key: 'current', label: '本期', numeric: true },
      { key: 'previous', label: '前期', numeric: true },
      { key: 'change', label: '較前期', numeric: true },
    ]
  }
  if (isContribution.value) {
    return [
      { key: 'entity', label: props.tab === 'customer-contribution' ? '客戶' : '商品' },
      moneyCol('currentAmount', '本期營收'),
      moneyCol('previousAmount', '前期營收'),
      { key: 'change', label: '變化額', numeric: true },
      { key: 'action', label: '來源' },
    ]
  }
  if (props.tab === 'backlog') {
    return [
      { key: 'supply', label: '供應狀態' },
      countCol('lineCount', '明細數'),
      moneyCol('amount', '未出貨金額'),
      { key: 'action', label: '來源' },
    ]
  }
  if (props.tab === 'shortage') {
    return [
      { key: 'entity', label: '公司料號・品名' },
      { key: 'risks', label: '風險原因' },
      { key: 'stock', label: '可用量／安全庫存', numeric: true },
      { key: 'coverage', label: '可支撐天數', numeric: true },
      { key: 'leadTime', label: '採購週期', numeric: true },
      { key: 'earliestDeliveryDate', label: '最早交期', format: dateText },
      { key: 'action', label: '查看' },
    ]
  }
  if (props.tab === 'suppliers') {
    return [
      { key: 'entity', label: '供應商' },
      countCol('closedLineCount', '結束明細數'),
      { key: 'onTimeRate', label: '準時率', numeric: true },
      {
        key: 'averageLeadTimeDays',
        label: '平均採購天數',
        numeric: true,
        format: (v) => formatNumber(v, 1),
      },
      { key: 'exceptionRate', label: '異常率', numeric: true, format: formatPercent },
      countCol('overduePurchaseOrderCount', '逾期採購單'),
      { key: 'action', label: '查看' },
    ]
  }
  if (props.tab === 'cooling') {
    return [
      { key: 'entity', label: '客戶' },
      { key: 'level', label: '風險等級' },
      { key: 'lastTradeDate', label: '最後交易日', format: dateText },
      { key: 'daysSinceLastTrade', label: '距上次天數', numeric: true },
      {
        key: 'averageCycleDays',
        label: '平均週期',
        numeric: true,
        format: (v) => formatNumber(v, 1),
      },
      moneyCol('averageMonthlyRevenue', '平均月營收'),
      { key: 'action', label: '查看' },
    ]
  }
  return [
    { key: 'bucket', label: '帳齡', format: (v) => AGING_LABELS[v] ?? v },
    countCol('count', '筆數'),
    moneyCol('outstandingAmount', '未收餘額'),
  ]
})

const DUE_COLUMNS = [
  { key: 'receivable', label: '應收單／客戶' },
  { key: 'dueDate', label: '收款期限', format: dateText },
  { key: 'state', label: '狀態' },
  countCol('daysPastDue', '逾期天數'),
  moneyCol('outstandingAmount', '未收餘額（含稅）'),
  { key: 'document', label: '來源單據' },
]

const nameOf = (row) => row.name ?? row.itemName ?? row.supplierName ?? row.customerName
const codeOf = (row) => row.code ?? row.itemCode ?? row.supplierCode ?? row.customerCode
const risksOf = (row) =>
  [...(row.stockRisks ?? []), ...(row.supplyRisks ?? [])]
    .map((r) => RISK_LABELS[r] ?? r)
    .join('、') || '未達警示'

function openRow(row) {
  if (isContribution.value) {
    emit('source', {
      kind: 'revenue',
      context: row.name,
      filters: { [props.tab === 'customer-contribution' ? 'customerId' : 'companyItemId']: row.id },
    })
  } else if (props.tab === 'backlog') {
    emit('source', {
      kind: 'backlog',
      title: `未出貨來源・${SUPPLY_LABELS[row.status] ?? row.status}`,
      filters: { supplyStatus: row.status },
    })
  } else {
    emit('inspect', { type: props.tab, row })
  }
}
</script>

<template>
  <div class="details" :class="{ stretched, contribution: isContribution }">
    <div v-if="stats.length" class="ana-four-metrics">
      <AnalyticsMetric v-for="stat in stats" :key="stat.title" v-bind="stat">
        <template #foot>{{ stat.foot }}</template>
      </AnalyticsMetric>
    </div>

    <section class="card block">
      <div class="ana-section-heading">
        <h3>{{ title }}</h3>
        <el-select
          v-if="tab === 'cooling'"
          v-model="coolingFilter"
          aria-label="依風險等級篩選"
          class="filter"
        >
          <el-option label="全部客戶" value="all" />
          <el-option label="高風險" value="high" />
          <el-option label="中風險" value="medium" />
          <el-option label="未達警示" value="normal" />
          <el-option label="資料不足" value="insufficient" />
        </el-select>
        <button
          v-if="tab === 'backlog'"
          type="button"
          class="ana-text-btn"
          @click="emit('source', { kind: 'backlog', title: '全部未出貨來源' })"
        >
          查看全部來源<AppIcon name="chevronRight" :size="15" />
        </button>
      </div>

      <div class="pair" :class="{ wide: isWide, 'full-table': tab === 'sales' }">
        <div>
          <AnalyticsChart
            :option="chartOption(tab, data)"
            :empty="chartEmpty(tab, data)"
            :label="title"
            :height="isWide ? 300 : pairHeight"
          />
          <p class="ana-footnote">{{ NOTES[tab] }}</p>
        </div>
        <div>
          <!-- 圖表旁的表格：高度同圖表，資料多時在框內往下捲，兩邊下方的說明對齊 -->
          <div
            :class="{ 'table-box': !isWide }"
            :style="isWide ? undefined : { '--pair-h': `${pairHeight}px` }"
            :tabindex="isWide ? undefined : 0"
            :role="isWide ? undefined : 'region'"
            :aria-label="isWide ? undefined : `${title}，可上下捲動`"
          >
            <AnalyticsTable :rows="rows" :columns="columns" :label="title">
              <template #label="{ row }">
                <button
                  v-if="row.source"
                  type="button"
                  class="ana-link"
                  @click="emit('source', { kind: row.source })"
                >
                  {{ row.label }}
                </button>
                <template v-else>{{ row.label }}</template>
              </template>
              <template #current="{ row }">
                <span class="mono">{{
                  row.money ? formatMoney(row.current) : formatNumber(row.current)
                }}</span>
              </template>
              <template #previous="{ row }">
                <span class="mono">{{
                  row.money ? formatMoney(row.previous) : formatNumber(row.previous)
                }}</span>
              </template>
              <template #entity="{ row }">
                <span :title="nameOf(row)">{{ nameOf(row) }}</span>
                <small class="ana-sub mono">{{ codeOf(row) }}</small>
              </template>
              <template #change="{ row }">
                <AnalyticsDelta
                  v-if="tab === 'sales'"
                  :metric="row"
                  :adverse="row.id === 'cancellationAmount'"
                  compact
                />
                <span
                  v-else
                  class="change mono"
                  :class="Number(row.change) > 0 ? 'ana-positive' : 'ana-negative'"
                >
                  <AppIcon :name="Number(row.change) > 0 ? 'arrowUp' : 'arrowDown'" :size="14" />{{
                    Number(row.change) > 0 ? '+' : ''
                  }}{{ formatMoney(row.change) }}
                </span>
              </template>
              <template #supply="{ row }">
                <span :class="{ 'ana-negative': SHORTAGE_SUPPLY_STATUSES.includes(row.status) }">{{
                  SUPPLY_LABELS[row.status] ?? row.status
                }}</span>
              </template>
              <template #risks="{ row }">{{ risksOf(row) }}</template>
              <template #stock="{ row }">
                <span class="mono"
                  >{{ formatNumber(row.stock.availableQty, 3) }} /
                  {{ formatNumber(row.stock.safetyStockQty, 3) }}</span
                >
                <small class="ana-sub">{{ unitLabelOf(row.baseUnit) }}</small>
              </template>
              <template #coverage="{ row }">
                <span class="mono" :title="ANALYTICS_NOTE_LABELS[row.stock.coverageNote]">{{
                  formatNumber(row.stock.coverageDays, 1)
                }}</span>
              </template>
              <template #leadTime="{ row }">
                <span class="mono" :title="ANALYTICS_NOTE_LABELS[row.stock.leadTimeNote]">{{
                  formatNumber(row.stock.averageLeadTimeDays, 1)
                }}</span>
              </template>
              <template #onTimeRate="{ row }">
                <span class="mono">{{ formatPercent(row.onTimeRate) }}</span>
                <small v-if="row.onTimeNote" class="ana-sub ana-warning">{{
                  ANALYTICS_NOTE_LABELS[row.onTimeNote]
                }}</small>
              </template>
              <template #level="{ row }">
                <span
                  :class="{
                    'ana-negative': row.level === 'HIGH',
                    'ana-warning': row.level === 'MEDIUM',
                    'ana-muted': !row.level,
                  }"
                  >{{ coolingLabel(row) }}</span
                >
              </template>
              <template #daysSinceLastTrade="{ row }">
                <span class="mono">{{
                  row.lastTradeDate ? formatNumber(row.daysSinceLastTrade) : '—'
                }}</span>
              </template>
              <template #action="{ row }">
                <button
                  type="button"
                  class="icon-btn"
                  :aria-label="`查看 ${nameOf(row) ?? SUPPLY_LABELS[row.status]}`"
                  @click="openRow(row)"
                >
                  <AppIcon name="chevronRight" :size="16" />
                </button>
              </template>
            </AnalyticsTable>
          </div>
          <p v-if="isContribution" class="ana-footnote">
            此處為營收變化額；點選箭頭可查看來源單據，並切換本期與前期。
          </p>
          <p v-else-if="tab === 'backlog'" class="ana-footnote">點選箭頭可查看來源單據。</p>
        </div>
      </div>
    </section>

    <!-- 接單與營收：近六個月的兩張趨勢圖（資料是同一支 API 的 trend，不隨所選期間變動） -->
    <section v-if="tab === 'sales'" class="card block">
      <div class="pair">
        <div v-for="chart in TREND_CHARTS" :key="chart.id">
          <div class="ana-section-heading">
            <h3>{{ chart.label }}</h3>
          </div>
          <AnalyticsChart
            :option="chartOption(chart.id, data)"
            :empty="chartEmpty(chart.id, data)"
            :label="chart.label"
          />
          <p class="ana-footnote">{{ chart.note }}</p>
        </div>
      </div>
    </section>

    <section v-if="tab === 'receivable'" class="card block">
      <div class="ana-section-heading">
        <h3>即將到期與逾期應收</h3>
      </div>
      <AnalyticsTable
        :rows="data.dueReceivables"
        :columns="DUE_COLUMNS"
        label="即將到期與逾期應收"
        row-key="receivableId"
      >
        <template #receivable="{ row }">
          <RouterLink
            v-if="authStore.hasPermission('RECEIVABLE_VIEW')"
            class="ana-link mono"
            :to="{ name: 'receivableDetail', params: { id: row.receivableId } }"
            >{{ row.receivableNumber }}</RouterLink
          >
          <span v-else class="mono">{{ row.receivableNumber }}</span>
          <small class="ana-sub">{{ row.customerName }}</small>
        </template>
        <template #state="{ row }">
          <span :class="row.daysPastDue > 0 ? 'ana-negative' : 'ana-warning'">{{
            row.daysPastDue > 0 ? '已逾期' : '即將到期'
          }}</span>
          <small v-if="row.status === 'PENDING_CONFIRMATION'" class="ana-sub ana-warning"
            >待財務確認</small
          >
        </template>
        <template #document="{ row }">
          <RouterLink
            v-if="authStore.hasPermission('SO_VIEW')"
            class="ana-link mono"
            :to="{ name: 'salesOrderDetail', params: { id: row.salesOrderId } }"
            >{{ row.soNumber }}</RouterLink
          >
          <span v-else class="mono">{{ row.soNumber }}</span>
          <small class="ana-sub mono">{{ row.doNumber }}</small>
        </template>
      </AnalyticsTable>
    </section>
  </div>
</template>

<style scoped>
.details {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
}

.block {
  padding: 16px 18px;
}

.filter {
  width: 160px;
}

/* 左邊圖表、右邊表格；欄位多的分頁籤（缺貨、供應商、降溫）改成上下排，表格才放得下 */
.pair {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  align-items: start;
  gap: 24px;
}

.pair.wide {
  grid-template-columns: minmax(0, 1fr);
}

/* 接單與營收：表格欄寬一點，列不會斷成兩行；高度跟著內容，不在框內捲 */
@media (min-width: 1101px) {
  .pair.full-table {
    grid-template-columns: minmax(0, 5fr) minmax(0, 6fr);
  }

  .full-table .table-box {
    height: auto;
    min-height: var(--pair-h, 300px);
  }
}

/* 圖表旁的表格：固定和圖表一樣高（pairHeight），表頭固定、內容往下捲 */
.table-box {
  height: var(--pair-h, 300px);
  overflow: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
}

.table-box :deep(thead th) {
  position: sticky;
  top: 0;
  z-index: 1;
  background: var(--card);
}

@media (max-width: 1100px) {
  .table-box {
    height: auto;
    overflow: visible;
  }
}

/* 撐滿剩下的高度：圖表和表格一起變高，表格資料多時在框內往下捲 */
@media (min-width: 1101px) {
  .stretched {
    flex: 1;
    min-height: 0;
  }

  .stretched > .block {
    display: flex;
    flex: 1;
    flex-direction: column;
    min-height: 0;
  }

  .stretched .pair {
    flex: 1;
    grid-template-rows: minmax(0, 1fr);
    align-items: stretch;
    min-height: 0;
  }

  /* 最多六筆，螢幕很高時不再拉長，長條才不會分太開 */
  .stretched .pair {
    max-height: 560px;
  }

  .stretched.contribution .pair {
    grid-template-columns: minmax(0, 5fr) minmax(0, 6fr);
  }

  /* 表格的列和左邊的長條對齊：標題列等於圖表上方的圖例區（42px），下面留圖表刻度的高度（35px），
     其餘的高度由每一列平均分配，跟長條的分配方式一樣（chartOptions 的 horizontal） */
  .stretched .table-box :deep(.table-wrap) {
    height: calc(100% - 35px);
  }

  .stretched .table-box :deep(.analysis-table) {
    height: 100%;
  }

  .stretched .table-box :deep(thead th) {
    height: 42px;
    padding-block: 0;
  }

  .stretched .pair > div {
    display: flex;
    flex-direction: column;
    min-height: 0;
  }

  /* 圖表元件的高度是寫在行內的固定 px，這裡改成跟著框走 */
  .stretched :deep(.chart-box) {
    flex: 1;
    height: auto !important;
    min-height: 0;
  }

  .stretched :deep(.chart-box > *) {
    position: absolute;
    inset: 0;
    height: auto;
  }

  .stretched .table-box {
    flex: 1;
    height: auto;
    min-height: 0;
  }
}

.change {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-weight: 600;
}

@media (max-width: 1100px) {
  .pair {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
