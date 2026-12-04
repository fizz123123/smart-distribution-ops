<script setup>
import { computed, provide, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import AnalyticsDetails from '@/components/dashboard/AnalyticsDetails.vue'
import AnalyticsInspection from '@/components/dashboard/AnalyticsInspection.vue'
import AnalyticsSources from '@/components/dashboard/AnalyticsSources.vue'
import AnalyticsState from '@/components/dashboard/AnalyticsState.vue'
import OverviewCards from '@/components/dashboard/OverviewCards.vue'
import OverviewFeatured from '@/components/dashboard/OverviewFeatured.vue'
import OperationalSummaryTab from '@/components/operationalSummaries/OperationalSummaryTab.vue'
import '@/components/dashboard/analytics.css'
import { useAnalytics } from '@/composables/useAnalytics'
import { useAsync } from '@/composables/useAsync'
import { availableAnalyticsTabs } from '@/config/analytics'
import { unitLabel } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { todayDate } from '@/utils/format'

// 營運儀表板（ANA-01）：用分頁籤切換營運總覽和八個分析，看得到哪些分頁籤依權限決定（config/analytics.js）。
// 資料來自五支分析 API（useAnalytics），查過的會留著，同一支資料給好幾個分頁籤和圖表共用。
// 期間不選時由後端決定：本月 1 日到今天，對上月同期。期間只影響營收、接單、貢獻和降溫的近期證據；
// 未出貨、缺貨、應收都是今天的狀態（06 號「期間與金額口徑」、D-083）。
// 目前在哪個分頁籤記在網址的 ?tab=，重新整理或把網址給別人都會停在同一頁。
const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

// 分頁籤
const tabs = computed(() => availableAnalyticsTabs(authStore.hasPermission))
const tabIds = computed(() => tabs.value.map((t) => t.id))
const activeTab = computed(
  () => tabs.value.find((t) => t.id === route.query.tab)?.id ?? tabs.value[0]?.id,
)
const current = computed(() => tabs.value.find((t) => t.id === activeTab.value))
function selectTab(id) {
  if (tabIds.value.includes(id)) router.replace({ query: { ...route.query, tab: id } })
}

// 期間：['2026-11-01', '2026-11-29']；清除後回到後端的預設期間
const range = ref(null)
const periodParams = computed(() =>
  range.value ? { from: range.value[0], to: range.value[1] } : {},
)
const { resources, load, invalidatePeriod } = useAnalytics(
  () => periodParams.value,
  (key) => tabs.value.some((t) => t.resource === key),
)
// 營運摘要分頁沒有分析資料（resource），內容由它自己載入
const currentState = computed(() =>
  current.value && !current.value.resource
    ? {}
    : (resources[current.value?.resource] ?? { error: '目前沒有可以查看的營運分析。' }),
)
// 後端回傳的期間（含比較的前期）；缺貨、應收沒有期間，借用其他已經查到的
const period = computed(
  () =>
    currentState.value.data?.period ??
    resources.overview.data?.period ??
    resources.sales.data?.period ??
    resources.cooling.data?.period ??
    null,
)
const asOf = computed(
  () => currentState.value.data?.asOf ?? resources.overview.data?.asOf ?? todayDate(),
)

function ensureCurrent() {
  if (current.value?.resource) load(current.value.resource)
}

// 來源單據抽屜、檢視抽屜
const source = ref(null)
const inspection = ref(null)
function openSource(request) {
  inspection.value = null
  source.value = request
}

watch(
  activeTab,
  () => {
    source.value = null
    inspection.value = null
    ensureCurrent()
  },
  { immediate: true },
)

function changeRange() {
  invalidatePeriod()
  source.value = null
  inspection.value = null
  ensureCurrent()
}

// 單位代碼的中文（抽屜和表格裡的數量會用到）；查不到就顯示代碼
const { data: units } = useAsync(fetchUnits)
provide('analyticsUnitLabel', (code) => unitLabel(units.value, code))

// 「計算方式」說明
const isHelpOpen = ref(false)
const HELP_ITEMS = [
  ['本期營收', '依已完成出貨的出貨單，以實際出貨日期計入期間，金額為未稅。'],
  ['本期淨接單額', '期間內核准的新訂單金額，扣除期間內核准取消的金額。'],
  [
    '本期與前期',
    '選擇整月時，與前面相同月數的完整月份比較；選擇其他日期區間時，與緊接在前、天數相同的區間比較。',
  ],
  [
    '變化額與變化率',
    '變化額為本期與前期的差額，變化率為差額占前期的比例。前期為 0 或資料不足時，不顯示變化率。',
  ],
  ['已接單未出貨', '已核准訂單中尚未出貨的金額。逾交期指交期已過、仍未出貨的部分。'],
  ['缺料影響金額', '供應狀態為「缺料待處理」或「採購延遲風險」的未出貨金額。'],
  [
    '交易降溫客戶',
    '中、高風險的客戶，依距上次交易的天數與平時的交易週期判斷。交易次數不足的客戶不評等級。',
  ],
  ['逾期應收與帳齡', '包含財務尚未確認的應收；已確認應收的未收餘額另外列出。金額為含稅。'],
  [
    '期間影響哪些數字',
    '營收、接單、客戶與商品貢獻，以及交易降溫的近期紀錄，會依所選期間計算。未出貨、缺貨與應收顯示目前狀況；趨勢與供應商表現固定為近六個月。',
  ],
]
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1>營運儀表板</h1>
        <p class="desc">營收與接單依所選期間計算，未出貨、缺貨、應收都是今天的狀態。</p>
      </div>
    </header>

    <section class="card nav-card" aria-label="分析分頁與期間">
      <el-tabs :model-value="activeTab" aria-label="營運分析分頁" @update:model-value="selectTab">
        <el-tab-pane v-for="tab in tabs" :key="tab.id" :name="tab.id" :label="tab.label" />
      </el-tabs>

      <div class="period-bar">
        <template v-if="current?.usesPeriod">
          <label class="field" for="dashboard-period">
            <span>期間</span>
            <el-date-picker
              id="dashboard-period"
              v-model="range"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="～"
              start-placeholder="起日"
              end-placeholder="迄日"
              :clearable="true"
              @change="changeRange"
            />
          </label>
          <!-- 查詢失敗時不顯示期間，免得和選的日期對不上 -->
          <p v-if="period && !currentState.error" class="period-note">
            <span>
              本期 <span class="mono">{{ period.from }}～{{ period.to }}</span>
              <template v-if="!period.periodComplete">（截至今日）</template>
            </span>
            <span>
              比較前期 <span class="mono">{{ period.previousFrom }}～{{ period.previousTo }}</span>
            </span>
            <span>
              狀態基準日 <span class="mono">{{ asOf }}</span>
            </span>
          </p>
        </template>
        <p v-else class="period-note">
          <span>
            {{ activeTab === 'suppliers' ? '近六個月的表現' : '目前的狀態' }}，截至
            <span class="mono">{{ asOf }}</span
            >；不受期間影響
          </span>
        </p>
        <button type="button" class="ana-text-btn help-btn" @click="isHelpOpen = true">
          <AppIcon name="question" :size="16" />計算方式
        </button>
      </div>
    </section>

    <OperationalSummaryTab v-if="activeTab === 'summary'" :params="periodParams" />
    <AnalyticsState v-else-if="current" :state="currentState" @retry="load(current.resource, true)">
      <div v-if="activeTab === 'overview'" class="overview">
        <OverviewCards
          :cards="resources.overview.data.cards"
          :tabs="tabIds"
          @navigate="selectTab"
        />
        <OverviewFeatured :data="resources.overview.data" @navigate="selectTab" />
      </div>
      <AnalyticsDetails
        v-else
        :key="activeTab"
        :tab="activeTab"
        :data="currentState.data"
        @source="openSource"
        @inspect="inspection = $event"
      />
    </AnalyticsState>
    <p v-else class="card state">目前沒有可以查看的營運分析。</p>
  </div>

  <AnalyticsSources :request="source" :period="period" :as-of="asOf" @close="source = null" />
  <AnalyticsInspection
    :request="inspection"
    :period="period"
    :as-of="asOf"
    @close="inspection = null"
    @source="openSource"
  />

  <el-dialog v-model="isHelpOpen" title="統計與計算方式" width="min(660px, 92vw)" append-to-body>
    <dl class="help-list">
      <div v-for="[label, text] in HELP_ITEMS" :key="label">
        <dt>{{ label }}</dt>
        <dd>{{ text }}</dd>
      </div>
    </dl>
    <template #footer>
      <el-button type="primary" @click="isHelpOpen = false">知道了</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding-top: 2px;
}

.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  min-height: var(--bar-h);
  padding: 4px var(--tools-w) 0 4px;
}

.page-head h1 {
  font-size: 24px;
  font-weight: 800;
  letter-spacing: 0.5px;
  color: var(--accent-strong);
}

.desc {
  margin-top: 4px;
  font-size: 14px;
  color: var(--ink-2);
}

/* 分頁籤和期間放在同一張卡片：上面分頁籤，下面期間 */
.nav-card {
  overflow: visible;
}

.nav-card :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 18px;
}

.period-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 20px;
  min-height: 56px;
  padding: 10px 18px;
}

.field {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  font-weight: 700;
  color: var(--ink-2);
}

.period-note {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 18px;
  font-size: 13px;
  color: var(--ink-3);
}

.help-btn {
  margin-left: auto;
}

.overview {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
}

.state {
  padding: 40px 14px;
  text-align: center;
  color: var(--ink-3);
}

.help-list {
  display: grid;
  gap: 14px;
  margin: 0;
}

.help-list dt {
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.help-list dd {
  margin: 2px 0 0;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--ink-2);
}
</style>
