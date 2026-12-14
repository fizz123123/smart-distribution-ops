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
import {
  CHARTS,
  availableAnalyticsTabs,
  isDefaultPeriod,
  periodShortcuts,
} from '@/config/analytics'
import { unitLabel } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { todayDate } from '@/utils/format'

// 營運儀表板（ANA-01）：用分頁籤切換營運總覽、營運摘要和八個分析，看得到哪些分頁籤依權限決定（config/analytics.js）。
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
const isSummary = computed(() => activeTab.value === 'summary')
const currentState = computed(() =>
  isSummary.value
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
// 內容少的分頁籤：寬螢幕時把卡片拉長到和側邊選單的底部切齊
const STRETCHED_TABS = ['customer-contribution', 'item-contribution', 'backlog']
const isStretched = computed(() => STRETCHED_TABS.includes(activeTab.value))
// 營運總覽：寬螢幕時整頁固定在畫面高度，下面的圖表吃掉剩下的高度，頁面不用捲動
const isOverview = computed(() => activeTab.value === 'overview')
const asOf = computed(
  () => currentState.value.data?.asOf ?? resources.overview.data?.asOf ?? todayDate(),
)

// 本期選擇器顯示的日期：沒有自己選時，顯示本月 1 日到今天（同後端的預設期間，本月累計）。
// 預設期間只拿來顯示，查詢時仍然不帶起迄日：自己帶同樣的日期，後端會改成和「緊接在前、天數相同」的區間比較。
// 選了本月 1 日到今天（例如快速選項「本月累計」）也當成預設期間，不帶起迄日
const pickerValue = computed({
  get: () => range.value ?? [`${todayDate().slice(0, 7)}-01`, todayDate()],
  set: (value) => {
    range.value = isDefaultPeriod(value, todayDate()) ? null : value
  },
})
// 快速選項：本月累計、上月、本季累計、上季、本年累計
const shortcuts = periodShortcuts(todayDate())

// 營運總覽可以切換的圖表；有些圖用的是別支分析的資料，切到才查
const chartId = ref('trend')
function ensureCurrent() {
  if (current.value?.resource) load(current.value.resource)
  if (activeTab.value === 'overview') {
    load(CHARTS.find((c) => c.id === chartId.value).resource)
    load('sales') // 未出貨卡的長條、缺料影響卡的圓環要用各供應狀態的金額
  }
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
watch(chartId, ensureCurrent)

// 期間改了就重查。看 range 而不是選擇器的 change 事件：從別的期間換回本月累計時，range 變回 null，
// 選擇器有時不會發出 change，畫面就停在舊的期間
watch(range, () => {
  invalidatePeriod()
  source.value = null
  inspection.value = null
  ensureCurrent()
})

// 單位代碼的中文（抽屜和表格裡的數量會用到）；查不到就顯示代碼
const { data: units } = useAsync(fetchUnits)
provide('analyticsUnitLabel', (code) => unitLabel(units.value, code))

// 營運摘要：新增摘要畫面寫出這裡選的本期，「產生摘要」用這段期間；有 AI_SUMMARY_GENERATE 才能產生
const canGenerate = computed(() => authStore.hasPermission('AI_SUMMARY_GENERATE'))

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
    '中、高風險的客戶，依距上次交易的天數與平時的交易週期判斷。交易次數不足的客戶不評定風險等級。',
  ],
  ['逾期應收與帳齡', '包含財務尚未確認的應收；已確認應收的未收餘額另外列出。金額為含稅。'],
  [
    '期間的影響範圍',
    '營收、接單、客戶與商品貢獻，以及交易降溫的近期紀錄，會依所選期間計算。未出貨、缺貨與應收顯示目前狀況；趨勢與供應商表現固定為近六個月。',
  ],
]
</script>

<template>
  <div class="page static" :class="{ fill: isSummary, stretch: isStretched, fit: isOverview }">
    <header class="page-head">
      <div>
        <h1>營運分析</h1>
      </div>
    </header>

    <section class="card nav-card" aria-label="分析分頁與期間">
      <el-tabs :model-value="activeTab" aria-label="營運分析分頁" @update:model-value="selectTab">
        <el-tab-pane v-for="tab in tabs" :key="tab.id" :name="tab.id" :label="tab.label" />
      </el-tabs>

      <div class="period-bar">
        <template v-if="current?.usesPeriod">
          <label class="field" for="dashboard-period">
            <span>本期</span>
            <el-date-picker
              id="dashboard-period"
              v-model="pickerValue"
              type="daterange"
              :shortcuts="shortcuts"
              value-format="YYYY-MM-DD"
              range-separator="～"
              start-placeholder="起日"
              end-placeholder="迄日"
              :clearable="Boolean(range)"
            />
          </label>
          <!-- 本期的日期在選擇器裡，這裡只寫比較前期與狀態基準日；查詢失敗時不顯示，免得和選的日期對不上 -->
          <p v-if="!isSummary && period && !currentState.error" class="period-note">
            <span v-if="!period.periodComplete">本期截至今日</span>
            <span>
              比較前期 <span class="mono">{{ period.previousFrom }}～{{ period.previousTo }}</span>
            </span>
            <span class="as-of">
              <AppIcon name="clock" :size="15" />狀態基準日
              <span class="mono">{{ asOf }}</span>
            </span>
          </p>
        </template>
        <p v-else class="period-note">
          <span class="as-of">
            <AppIcon name="clock" :size="15" />
            <span>
              {{ activeTab === 'suppliers' ? '近六個月的表現' : '目前的狀態' }}，截至
              <span class="mono">{{ asOf }}</span
              >；不受期間影響
            </span>
          </span>
        </p>
        <button
          v-if="!isSummary"
          type="button"
          class="ana-text-btn help-btn"
          @click="isHelpOpen = true"
        >
          <AppIcon name="question" :size="16" />計算方式
        </button>
      </div>
    </section>

    <OperationalSummaryTab
      v-if="isSummary"
      :can-generate="canGenerate"
      :params="periodParams"
      :period="pickerValue"
    />
    <AnalyticsState v-else-if="current" :state="currentState" @retry="load(current.resource, true)">
      <div v-if="activeTab === 'overview'" class="overview">
        <OverviewCards
          :cards="resources.overview.data.cards"
          :pending="resources.overview.data.pending"
          :supply-statuses="resources.sales.data?.backlog.bySupplyStatus ?? null"
          :tabs="tabIds"
          @navigate="selectTab"
        />
        <OverviewFeatured
          v-model:chart-id="chartId"
          :data="resources.overview.data"
          :resources="resources"
          fill
          @navigate="selectTab"
          @retry="load($event, true)"
        />
      </div>
      <AnalyticsDetails
        v-else
        :key="activeTab"
        :stretched="isStretched"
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
      <el-button type="primary" @click="isHelpOpen = false">確定</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
  padding-top: 2px;
}

/* 營運摘要分頁：頁面不捲動，摘要內容和紀錄撐滿剩下的高度，在框裡捲動 */
.page.fill {
  height: calc(100vh - 28px);
  min-height: 640px;
}

.page.fill > .page-head,
.page.fill > .nav-card {
  flex: none;
}

@media (max-width: 900px) {
  .page.fill {
    height: auto;
  }
}

/* 客戶營收貢獻、商品營收貢獻、未出貨：卡片拉長到和側邊選單的底部切齊（AnalyticsDetails 的 .stretched） */
@media (min-width: 1101px) {
  .page.stretch {
    height: calc(100vh - 28px);
    min-height: 700px;
  }

  .page.stretch > .page-head,
  .page.stretch > .nav-card {
    flex: none;
  }
}

@media (min-width: 1101px) {
  .page.fit {
    height: calc(100vh - 28px);
    min-height: 966px; /* 圖表最矮 180px 時的頁面高度；畫面更矮時不再壓縮，改成整頁捲動 */
  }

  .page.fit > .page-head,
  .page.fit > .nav-card {
    flex: none;
  }

  .page.fit > .overview {
    flex: 1;
    min-height: 0;
  }

  .page.fit .overview > .featured {
    flex: 1;
    min-height: 0;
  }
}

.page-head {
  display: flex;
  align-items: flex-end; /* 標題和詳情頁的標題（客戶名稱、單號）同一個高度 */
  justify-content: space-between;
  gap: 16px;
  min-height: calc(var(--bar-h) + var(--title-space)); /* 上面留和詳情頁「頁面位置」一樣的高度 */
  margin-bottom: var(--head-gap);
  padding: 0 var(--tools-w) 0 4px;
}

.page-head h1 {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: var(--accent-strong);
}

.desc {
  margin-top: 4px;
  font-size: 15px;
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
  font-size: 14px;
  font-weight: 700;
  color: var(--ink-2);
}

/* 比較前期、狀態基準日：標籤深灰，日期深墨色加粗，一行文字 */
.period-note {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 20px;
  font-size: 15px;
  color: var(--ink-2);
}

.period-note .mono {
  font-weight: 600;
  color: var(--ink);
}

/* 狀態基準日前面的時鐘圖示：未出貨、缺貨、應收是這一天的狀態 */
.as-of {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.as-of > .icon {
  flex: none;
  color: var(--accent);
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
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.help-list dd {
  margin: 2px 0 0;
  font-size: 14.5px;
  line-height: 1.7;
  color: var(--ink-2);
}
</style>
