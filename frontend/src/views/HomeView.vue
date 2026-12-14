<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import WorkbenchRow from '@/components/workbench/WorkbenchRow.vue'
import { buildWorkbench, dateLabel, workbenchPanels, workbenchSources } from '@/config/workbench'
import { useAuthStore } from '@/stores/auth'
import { todayDate } from '@/utils/format'

// 我的工作台（HOME-01）：所有人登入後的第一頁。
// 左邊是「待辦事項」：還沒完成的事都在這裡，用狀態標籤分開（待核准、待修正、草稿、送審中……），
// 右邊是「追蹤事項」：近期事項（未來一週的交貨、到貨、出貨、收款期限，天數見 UPCOMING_DAYS）與依角色的清單
// （業務：訂單進度；採購：近期收貨）。各角色看到什麼見 config/workbench.js。
const authStore = useAuthStore()

const today = ref(todayDate())
const mobileView = ref('work') // 窄螢幕：待辦事項或追蹤事項

const sources = computed(() => workbenchSources(authStore.hasPermission, authStore.canApprove))
const panels = computed(() => workbenchPanels(authStore.hasPermission))
const results = ref({})
const errors = ref([])
const isLoading = ref(true)

const work = computed(() => buildWorkbench(sources.value, panels.value, results.value, today.value))
// 右邊追蹤事項：多張清單時用標籤切換，預設第一張
// 有日期事件的角色才有「近期事項」（營運主管只有待核准，就沒有）
const DATED_TABS = [
  'delivery',
  'arrival',
  'receiving',
  'picking',
  'shipping',
  'confirming',
  'collection',
]
const hasUpcoming = computed(() => sources.value.some((s) => DATED_TABS.includes(s.tab)))
// 近期事項：依日期分組，每組一個日期標題
const upcomingPanel = computed(() => {
  const groups = new Map()
  for (const e of work.value.upcoming) {
    if (!groups.has(e.date)) groups.set(e.date, [])
    groups.get(e.date).push(e)
  }
  return {
    key: 'upcoming',
    title: '近期事項',
    note: '未來一週的交貨、到貨、出貨及收款事項',
    upcoming: true,
    rows: work.value.upcoming,
    groups: [...groups.entries()].map(([date, rows]) => ({
      date,
      label: `${date === today.value ? '今日・' : ''}${dateLabel(date)}`,
      rows,
    })),
  }
})
const sidePanels = computed(() => [
  ...(hasUpcoming.value ? [upcomingPanel.value] : []),
  ...work.value.panels,
])
const activePanel = ref('')
const currentPanel = computed(
  () => sidePanels.value.find((p) => p.key === activePanel.value) ?? sidePanels.value[0],
)

// 標籤：預設「全部」；重新載入後選中的標籤沒資料了，就回到全部
// 只有一種狀態時（例如營運主管只有待核准），「全部」和那個標籤內容一樣，不顯示「全部」
const activeTab = ref('all')
const hasAllTab = computed(() => work.value.tabs.length > 1)
const currentTab = computed(() => (hasAllTab.value ? activeTab.value : work.value.tabs[0]?.id))
const allRows = computed(() => work.value.tabs.flatMap((tab) => tab.rows))
const visibleRows = computed(() =>
  currentTab.value === 'all'
    ? allRows.value
    : (work.value.tabs.find((tab) => tab.id === currentTab.value)?.rows ?? []),
)

// 各來源一起查；有的失敗時其他照常顯示，失敗的列在上方
async function load() {
  isLoading.value = true
  errors.value = []
  // 近期清單裡有自己查資料的（load）才一起查；用待辦資料組成的不用另外查
  const all = [...sources.value, ...panels.value.filter((p) => p.load)]
  const outcomes = await Promise.allSettled(all.map((s) => s.load()))
  const next = {}
  outcomes.forEach((outcome, i) => {
    const source = all[i]
    if (outcome.status === 'fulfilled') next[source.key] = outcome.value
    else
      errors.value.push({
        key: source.key,
        label: source.label ?? source.title,
        message: outcome.reason?.message,
      })
  })
  results.value = next
  if (activeTab.value !== 'all' && !work.value.tabs.some((t) => t.id === activeTab.value)) {
    activeTab.value = 'all'
  }
  isLoading.value = false
}

// 頁面一直開著時，跨過午夜要換成新的今天
let timer
onMounted(() => {
  load()
  timer = setInterval(() => (today.value = todayDate()), 60000)
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <div class="workbench">
    <header class="page-head">
      <h1>工作台</h1>
      <time :datetime="today" class="mono">{{ today.replaceAll('-', '/') }}</time>
    </header>

    <section v-if="errors.length" class="load-error" role="alert">
      <div>
        <strong>部分資料未能載入，待辦與追蹤事項可能不完整。</strong>
        <p v-for="e in errors" :key="e.key">{{ e.label }}：{{ e.message }}</p>
      </div>
      <button type="button" class="btn" @click="load">重新載入</button>
    </section>

    <div class="mobile-tabs" role="group" aria-label="工作台檢視">
      <button type="button" :aria-pressed="mobileView === 'work'" @click="mobileView = 'work'">
        待辦事項
      </button>
      <button
        v-if="sidePanels.length"
        type="button"
        :aria-pressed="mobileView === 'tracking'"
        @click="mobileView = 'tracking'"
      >
        追蹤事項
      </button>
    </div>

    <div
      class="body"
      :class="{ 'no-side': !sidePanels.length }"
      :data-view="mobileView"
      :aria-busy="isLoading"
    >
      <!-- 白底卡片固定填滿左欄高度，不會因為筆數多寡忽長忽短；清單在卡片裡捲動 -->
      <div class="work-column">
        <div v-if="!isLoading && !sources.length" class="card empty">
          <h2>此帳號目前沒有待辦工作</h2>
          <p>此帳號沒有待處理的單據。</p>
        </div>
        <!-- 標題同右邊的追蹤事項：圖示＋標題，下面接狀態標籤 -->
        <section v-else class="card section" aria-labelledby="workbench-todo-title">
          <header>
            <AppIcon name="check" :size="19" />
            <h2 id="workbench-todo-title">待辦事項</h2>
          </header>
          <!-- 標籤樣式同清單頁（ListPage 的 modern）：底線分頁籤，後面的筆數用小方塊 -->
          <nav v-if="work.tabs.length" class="tabs" aria-label="依狀態篩選待辦事項">
            <button
              v-if="hasAllTab"
              type="button"
              class="tab all"
              :aria-pressed="currentTab === 'all'"
              @click="activeTab = 'all'"
            >
              全部<span class="tab-count">{{ allRows.length }}</span>
            </button>
            <button
              v-for="tab in work.tabs"
              :key="tab.id"
              type="button"
              class="tab"
              :class="tab.id"
              :aria-pressed="currentTab === tab.id"
              @click="activeTab = tab.id"
            >
              {{ tab.label }}<span class="tab-count">{{ tab.rows.length }}</span>
            </button>
          </nav>
          <div class="list-scroll" tabindex="0" role="region" aria-label="待辦事項，可上下捲動">
            <p v-if="isLoading" class="section-empty loading-hint" role="status">
              正在載入待辦與追蹤事項…
            </p>
            <ul v-else-if="visibleRows.length" class="list">
              <li v-for="item in visibleRows" :key="item.key">
                <WorkbenchRow :item="item" />
              </li>
            </ul>
            <p v-else class="section-empty">
              {{ errors.length ? '資料未完整載入，請重新載入。' : '目前沒有待辦事項。' }}
            </p>
          </div>
          <!-- 底部一列同清單頁的分頁列：灰線＋筆數；沒有分頁，清單在上面往下捲 -->
          <footer v-if="!isLoading" class="list-foot">共 {{ visibleRows.length }} 筆</footer>
        </section>
      </div>

      <!-- 追蹤事項：一張卡撐滿右欄；近期事項＋角色的清單（訂單進度、近期收貨），
           只有一張時不顯示標籤，有好幾張時用標籤切換 -->
      <aside v-if="sidePanels.length" class="agenda" aria-labelledby="workbench-tracking-title">
        <section v-if="currentPanel" class="card agenda-section">
          <header>
            <AppIcon name="list" :size="19" />
            <h2 id="workbench-tracking-title">追蹤事項</h2>
            <span v-if="!isLoading && sidePanels.length === 1" class="count mono">{{
              currentPanel.rows.length
            }}</span>
          </header>
          <nav v-if="sidePanels.length > 1" class="panel-tabs" aria-label="切換追蹤事項">
            <button
              v-for="panel in sidePanels"
              :key="panel.key"
              type="button"
              class="panel-tab"
              :aria-pressed="currentPanel.key === panel.key"
              @click="activePanel = panel.key"
            >
              {{ panel.title
              }}<span v-if="!isLoading" class="tab-count">{{ panel.rows.length }}</span>
            </button>
          </nav>
          <p class="period">{{ currentPanel.note }}</p>
          <div class="agenda-scroll" tabindex="0" role="region" aria-label="追蹤事項，可上下捲動">
            <p v-if="isLoading" class="agenda-empty loading-hint">載入中…</p>
            <!-- 近期事項：依日期分組 -->
            <template v-else-if="currentPanel.upcoming && currentPanel.rows.length">
              <div v-for="group in currentPanel.groups" :key="group.date" class="day-group">
                <h3 class="day-head">
                  {{ group.label }}<span class="tab-count">{{ group.rows.length }}</span>
                </h3>
                <ul class="event-list">
                  <li v-for="item in group.rows" :key="item.key">
                    <WorkbenchRow :item="item" event />
                  </li>
                </ul>
              </div>
            </template>
            <ul v-else-if="currentPanel.rows.length" class="event-list">
              <li v-for="item in currentPanel.rows" :key="item.key">
                <WorkbenchRow
                  :item="item"
                  :compact="!currentPanel.orders"
                  :order="currentPanel.orders"
                />
              </li>
            </ul>
            <p v-else class="agenda-empty">
              {{
                currentPanel.upcoming
                  ? '未來一週無排定事項；逾期事項請至待辦事項查看。'
                  : '目前無資料。'
              }}
            </p>
          </div>
        </section>
      </aside>
    </div>
  </div>
</template>

<style scoped>
/* 寬螢幕時整頁固定在視窗高度，左邊工作清單、右邊日曆各自捲動 */
.workbench {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 28px);
  min-height: 0;
  padding-top: 2px;
  font-variant-numeric: tabular-nums;
  color: var(--ink);
}

.page-head {
  display: flex;
  flex: none;
  align-items: flex-end; /* 標題和詳情頁的標題（客戶名稱、單號）同一個高度 */
  flex-wrap: wrap;
  gap: 6px 16px;
  min-height: calc(var(--bar-h) + var(--title-space)); /* 上面留和詳情頁「頁面位置」一樣的高度 */
  margin-bottom: calc(var(--gap) + var(--head-gap));
  padding: 0 var(--tools-w) 0 4px;
}

/* 大標：同清單頁（ListPage）的大小與粗細 */
.page-head h1 {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: var(--accent-strong);
}

.page-head time {
  padding-bottom: 5px;
  font-size: 14px;
  color: var(--ink-3);
}

.load-error {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  max-height: 150px;
  margin-bottom: 12px;
  padding: 12px 16px;
  overflow: auto;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  font-size: 13px;
  color: var(--danger);
}

.load-error p {
  margin-top: 4px;
}

.mobile-tabs {
  display: none;
}

.body {
  display: grid;
  flex: 1;
  grid-template-columns: minmax(0, 1fr) 400px;
  gap: var(--gap);
  min-height: 0;
}

/* 沒有角色清單（例如營運主管）：中間撐滿 */
.body.no-side {
  grid-template-columns: minmax(0, 1fr);
}

.work-column {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
  min-height: 0;
  /* 卡片底部切齊側邊選單的底部，不另外留白 */
  overflow-y: auto;
}

/* 卡片撐滿左欄，標題與標籤固定，清單在裡面捲動 */
.section {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 320px;
}

.section > header,
.tabs {
  flex: none;
}

.list-foot {
  display: flex;
  flex: none;
  align-items: center;
  min-height: 57px;
  padding: 12px 20px;
  border-top: 1px solid var(--line);
  font-size: 14px;
  color: var(--ink-2);
}

.list-scroll {
  flex: 1;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
}

.section > header,
.agenda-section > header {
  display: flex;
  align-items: center;
  gap: 9px;
  color: var(--accent-strong);
}

/* 待辦事項的標題：和右邊追蹤事項的標題對齊，下面直接接標籤列 */
.section > header {
  padding: 16px 20px 0;
}

.section h2,
.agenda-section h2 {
  font-size: 17px;
  font-weight: 600;
  line-height: 1.5;
}

.count {
  min-width: 26px;
  padding: 2px 8px;
  border-radius: 5px;
  background: var(--warning-soft);
  font-size: 14px;
  font-weight: 700;
  text-align: center;
  color: var(--due);
}

/* 底線分頁籤，同清單頁 */
.tabs {
  display: flex;
  gap: 26px;
  min-width: 0;
  padding: 0 20px;
  overflow-x: auto;
  border-bottom: 1px solid var(--line-soft);
}

.tab {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 8px;
  padding: 13px 0 11px;
  border: 0;
  border-bottom: 2px solid transparent;
  background: none;
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
  color: var(--ink-2);
}

.tab:hover {
  color: var(--accent-strong);
}

.tab[aria-pressed='true'] {
  border-bottom-color: var(--accent);
  color: var(--accent-strong);
}

/* 筆數小方塊；待核准、送審中用橘色，待修正用紅色，同清單頁的狀態色 */
.tab-count {
  min-width: 24px;
  padding: 1px 6px;
  border-radius: var(--r-xs);
  background: var(--accent-soft);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 700; /* 數字標籤一律加粗 */
  line-height: 1.6;
  text-align: center;
  color: var(--ink-2);
}

/* 「全部」與狀態類的分頁籤：顏色同清單頁、同狀態標籤（全部灰、待核准與送審中琥珀、待修正紅、草稿草稿藍）；
   職務類的分頁籤（待交貨、待採購…）用職務色（紫），見下方 */
.tab.all .tab-count {
  background: #eef1f3;
  color: #5f7482;
}

.tab:is(.approvals, .submitted) .tab-count {
  background: var(--warning-soft);
  color: var(--warning);
}

.tab.draft .tab-count {
  background: #e8eff7;
  color: #3b6a9a;
}

.tab.returned .tab-count {
  background: var(--danger-soft);
  color: var(--danger);
}

.list {
  margin: 0;
  padding: 0 12px;
  list-style: none;
}

/* 每一列下面都有灰線，只有一筆時也一樣（同清單頁） */
.list > li {
  border-bottom: 1px solid var(--line-soft);
}

.event-list > li + li {
  border-top: 1px solid var(--line-soft);
}

.section-empty {
  padding: 18px 20px;
  font-size: 14px;
  color: var(--ink-3);
}

.empty {
  padding: 36px 20px;
  font-size: 14px;
  color: var(--ink-3);
}

.empty h2 {
  margin-bottom: 8px;
  font-size: 18px;
  font-weight: 600;
  color: var(--ink);
}

/* 右欄的追蹤事項和左邊的待辦卡片等高：標題、標籤固定，清單在卡片裡捲動 */
.agenda {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.agenda-section {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  padding: 16px 16px 8px;
}

.agenda-scroll {
  flex: 1;
  min-height: 0;
  margin-right: -8px;
  padding-right: 8px;
  overflow: auto;
  overscroll-behavior: contain;
}

.period {
  flex: none;
  margin: 6px 0 10px;
  font-size: 14px;
  line-height: 1.6;
  color: var(--ink-3);
}

/* 追蹤事項有好幾張清單時的標籤，樣式同待辦事項的底線標籤；放不下時橫向捲動 */
.panel-tabs {
  display: flex;
  flex: none;
  gap: 20px;
  margin: 8px 0 0;
  overflow-x: auto;
  border-bottom: 1px solid var(--line-soft);
  scrollbar-width: none;
}

/* 近期事項的日期標題 */
.day-group + .day-group {
  margin-top: 14px;
}

.day-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 4px;
  font-size: 15px;
  font-weight: 600;
  color: var(--accent-strong);
}

.panel-tab {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex: none;
  padding: 8px 0 9px;
  border: 0;
  border-bottom: 2px solid transparent;
  background: none;
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
  color: var(--ink-2);
}

.panel-tab:hover {
  color: var(--accent-strong);
}

.panel-tab[aria-pressed='true'] {
  border-bottom-color: var(--accent);
  color: var(--accent-strong);
}

/* 職務色（紫）：追蹤事項分頁籤與日期旁的筆數、待辦事項裡職務類分頁籤的筆數 */
.panel-tab .tab-count,
.day-head .tab-count,
.tab:is(.planning, .delivery, .arrival, .receiving, .picking, .shipping, .confirming, .collection)
  .tab-count {
  background: var(--role-soft);
  color: var(--role);
}

.event-list {
  margin: 0;
  padding: 0;
  list-style: none;
  border-top: 1px solid var(--line-soft);
}

.agenda-empty {
  padding: 12px 0 4px;
  border-top: 1px solid var(--line-soft);
  font-size: 14px;
  line-height: 1.8;
  color: var(--ink-3);
}

/* 捲軸平常隱藏，滑鼠移到那一塊或鍵盤停在裡面時才淡淡出現 */
.list-scroll,
.agenda-scroll {
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}

.list-scroll:is(:hover, :focus-within),
.agenda-scroll:is(:hover, :focus-within) {
  scrollbar-color: var(--control-line) transparent;
}

.list-scroll::-webkit-scrollbar,
.agenda-scroll::-webkit-scrollbar {
  width: 6px;
}

.list-scroll::-webkit-scrollbar-thumb,
.agenda-scroll::-webkit-scrollbar-thumb {
  border-radius: 3px;
  background: transparent;
}

.list-scroll:is(:hover, :focus-within)::-webkit-scrollbar-thumb,
.agenda-scroll:is(:hover, :focus-within)::-webkit-scrollbar-thumb {
  background: var(--control-line);
}

.workbench :is(button, a, [tabindex]):focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}

@media (min-width: 1700px) {
  .body {
    grid-template-columns: minmax(0, 1fr) 440px;
  }
}

@media (max-width: 1250px) {
  .body {
    grid-template-columns: minmax(0, 1fr) 320px;
    gap: var(--gap);
  }

  .list {
    padding-inline: 6px;
  }
}

/* 窄螢幕：待辦事項與追蹤事項切換顯示，整頁正常往下捲 */
@media (max-width: 1100px) {
  .workbench {
    height: auto;
  }

  .mobile-tabs {
    display: flex;
    flex: none;
    gap: 4px;
    margin-bottom: 12px;
    padding-bottom: 10px;
    border-bottom: 1px solid var(--line);
  }

  .mobile-tabs button {
    padding: 8px 14px;
    border: 0;
    border-radius: var(--r-xs);
    background: transparent;
    font-size: 14px;
    font-weight: 500;
    color: var(--ink-3);
  }

  .mobile-tabs button[aria-pressed='true'] {
    background: var(--accent-strong);
    font-weight: 600;
    color: #fff;
  }

  .body {
    display: block;
  }

  .body[data-view='work'] .agenda,
  .body[data-view='tracking'] .work-column {
    display: none;
  }

  .list-scroll,
  .agenda-scroll {
    overflow: visible;
  }

  .agenda {
    display: block;
    max-width: 600px;
    margin: 0 auto;
  }
}

@media (max-width: 700px) {
  .section > header {
    padding-inline: 14px;
  }
}
</style>
