<script setup>
import { computed, inject, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'

import { fetchAnalyticsSources } from '@/api/analytics'
import AnalyticsTable from '@/components/dashboard/AnalyticsTable.vue'
import { SUPPLY_LABELS } from '@/config/analytics'
import { useAuthStore } from '@/stores/auth'
import { dateText, formatNumber, rangeText, sourceParams } from '@/utils/analyticsFormat'
import { formatMoney } from '@/utils/format'

// 來源單據抽屜：某個分析數字是由哪些單據加起來的（GET /analytics/sales/*-sources，後端分頁）。
// request 有值就打開：{ kind, title?, context?, filters? }
// - kind：revenue 營收、newOrder 新增接單、cancellation 取消、backlog 未出貨
// - context：對象名稱（例如客戶名稱），顯示在標題前面；filters：customerId、companyItemId、supplyStatus…
// 期間型的來源可以切換本期／前期，也可以換來源種類；未出貨是目前狀態，不帶期間。
// 排序由後端固定，這裡不提供排序。
const props = defineProps({
  request: { type: Object, default: null },
  period: { type: Object, default: null }, // 後端回傳的期間（含前期）
  asOf: { type: String, default: '' },
})
const emit = defineEmits(['close'])

const unitLabelOf = inject('analyticsUnitLabel', (code) => code)
const authStore = useAuthStore()

const KINDS = [
  { label: '營收來源', value: 'revenue' },
  { label: '新增接單來源', value: 'newOrder' },
  { label: '取消來源', value: 'cancellation' },
]
const kind = ref('revenue')
const comparison = ref('current') // current 本期、previous 前期
const page = ref(1)
const size = ref(20)
const result = ref(null)
const loading = ref(false)
const error = ref('')
let controller
let disposed = false

const isBacklog = computed(() => props.request?.kind === 'backlog')
const selectedPeriod = computed(() =>
  comparison.value === 'previous' && props.period
    ? { from: props.period.previousFrom, to: props.period.previousTo }
    : props.period,
)
const title = computed(() => {
  if (isBacklog.value) return props.request.title || '未出貨來源'
  const periodLabel = comparison.value === 'previous' ? '前期' : '本期'
  const kindLabel = KINDS.find((item) => item.value === kind.value)?.label ?? '來源明細'
  return [props.request?.context, periodLabel + kindLabel].filter(Boolean).join('・')
})

async function load() {
  controller?.abort()
  if (!props.request) return
  const own = new AbortController()
  controller = own
  loading.value = true
  error.value = ''
  result.value = null
  try {
    const data = await fetchAnalyticsSources(
      kind.value,
      sourceParams(kind.value, selectedPeriod.value, props.request.filters, page.value, size.value),
      own.signal,
    )
    if (!own.signal.aborted && !disposed) result.value = data
  } catch (e) {
    if (!own.signal.aborted && !disposed) error.value = e.message || '來源載入失敗，請重新載入。'
  } finally {
    if (controller === own) loading.value = false
  }
}

function reloadFirst() {
  page.value = 1
  load()
}

watch(
  () => props.request,
  (request) => {
    controller?.abort()
    if (request) {
      page.value = 1
      comparison.value = 'current'
      kind.value = request.kind
      load()
    } else {
      result.value = null
    }
  },
)
onBeforeUnmount(() => {
  disposed = true
  controller?.abort()
})

const columns = computed(() => {
  const dateLabel = { backlog: '交期', revenue: '出貨日' }[kind.value] ?? '核准日'
  const cols = [
    { key: 'date', label: dateLabel },
    { key: 'document', label: '來源單據' },
    { key: 'customer', label: '客戶' },
  ]
  if (kind.value !== 'newOrder') {
    cols.push(
      { key: 'item', label: '商品' },
      { key: 'quantity', label: kind.value === 'backlog' ? '剩餘數量' : '數量', numeric: true },
    )
  }
  cols.push({ key: 'amount', label: '金額（未稅）', numeric: true, format: formatMoney })
  if (kind.value === 'backlog') {
    cols.push({ key: 'supplyStatus', label: '供應狀態', format: (v) => SUPPLY_LABELS[v] ?? v })
  }
  return cols
})
</script>

<template>
  <el-drawer
    :model-value="!!request"
    class="form-drawer"
    direction="rtl"
    size="min(1080px, 100vw)"
    append-to-body
    @update:model-value="!$event && emit('close')"
  >
    <template #header>
      <h2 class="drawer-title">{{ title }}</h2>
      <p class="drawer-lead">
        {{
          isBacklog
            ? `目前尚未出貨的需求・截至 ${dateText(asOf)}・依交期排序，不受所選期間影響`
            : `期間 ${rangeText(selectedPeriod)}`
        }}
      </p>
    </template>

    <template v-if="request">
      <div v-if="!isBacklog" class="toolbar">
        <el-segmented
          v-model="comparison"
          :options="[
            { label: '本期', value: 'current' },
            { label: '前期', value: 'previous' },
          ]"
          aria-label="來源期間"
          @change="reloadFirst"
        />
        <el-select v-model="kind" aria-label="來源種類" class="kind" @change="reloadFirst">
          <el-option v-for="k in KINDS" :key="k.value" :label="k.label" :value="k.value" />
        </el-select>
      </div>

      <div v-if="loading" class="ana-state loading-hint" role="status">載入中…</div>
      <div v-else-if="error" class="ana-state ana-error" role="alert">
        <p>{{ error }}</p>
        <button type="button" class="btn" @click="load">重新載入</button>
      </div>
      <template v-else-if="result">
        <AnalyticsTable :rows="result.content" :columns="columns" label="分析來源單據">
          <template #date="{ row }">
            <span class="mono">{{
              dateText(row.shipmentDate ?? row.approvedDate ?? row.deliveryDate)
            }}</span>
            <small v-if="row.overdue" class="ana-sub ana-negative">逾交期</small>
          </template>
          <template #document="{ row }">
            <RouterLink
              v-if="authStore.hasPermission('SO_VIEW') && row.salesOrderId"
              class="ana-link mono"
              :to="{ name: 'salesOrderDetail', params: { id: row.salesOrderId } }"
              >{{ row.soNumber }}</RouterLink
            >
            <span v-else class="mono">{{ row.soNumber }}</span>
            <small v-if="row.doNumber" class="ana-sub mono">
              <RouterLink
                v-if="authStore.hasPermission('DO_VIEW')"
                class="ana-link"
                :to="{ name: 'deliveryOrderDetail', params: { id: row.deliveryOrderId } }"
                >{{ row.doNumber }}</RouterLink
              >
              <template v-else>{{ row.doNumber }}</template>
            </small>
            <small v-if="row.cancellationNumber" class="ana-sub mono">{{
              row.cancellationNumber
            }}</small>
          </template>
          <template #customer="{ row }">
            {{ row.customerName }}<small class="ana-sub mono">{{ row.customerCode }}</small>
          </template>
          <template #item="{ row }">
            {{ row.itemName }}<small class="ana-sub mono">{{ row.itemCode }}</small>
          </template>
          <template #quantity="{ row }">
            <span class="mono">{{ formatNumber(row.quantity ?? row.remainingQuantity, 3) }}</span>
            {{ unitLabelOf(row.unit) }}
          </template>
        </AnalyticsTable>
        <div class="pager">
          <el-pagination
            v-model:current-page="page"
            v-model:page-size="size"
            :page-sizes="[20, 50, 100]"
            :total="result.totalElements"
            layout="total, sizes, prev, pager, next"
            @current-change="load"
            @size-change="reloadFirst"
          />
        </div>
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

.drawer-lead {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink-3);
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 16px;
  margin-bottom: 14px;
}

.kind {
  width: 180px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 14px;
}
</style>
