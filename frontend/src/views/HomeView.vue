<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import WorkbenchCalendar from '@/components/workbench/WorkbenchCalendar.vue'
import WorkbenchRow from '@/components/workbench/WorkbenchRow.vue'
import { addDays, buildWorkbench, dateLabel, workbenchSources } from '@/config/workbench'
import { useAuthStore } from '@/stores/auth'
import { todayDate } from '@/utils/format'

// 我的工作台（HOME-01）：所有人登入後的第一頁。
// 左邊是依權限組出的工作區塊（待核准、待辦、追蹤、收貨、出貨、應收），右邊是月曆、當日與未來 7 天的事件。
// 資料來源與每一列怎麼顯示見 config/workbench.js；每個來源只查第一頁，完整資料從區塊底部連到清單。
const authStore = useAuthStore()

const today = ref(todayDate())
const selected = ref(today.value)
const month = ref(today.value.slice(0, 7))
const mobileView = ref('work') // 窄螢幕：工作清單或日曆與事件

const sources = computed(() => workbenchSources(authStore.hasPermission, authStore.canApprove))
const results = ref({})
const errors = ref([])
const isLoading = ref(true)

const work = computed(() => buildWorkbench(sources.value, results.value, today.value))
const selectedEvents = computed(() => work.value.events.filter((e) => e.date === selected.value))
const upcoming = computed(() =>
  work.value.events.filter((e) => e.date > today.value && e.date <= addDays(today.value, 7)),
)
const upcomingDays = computed(() => [...new Set(upcoming.value.map((e) => e.date))])

// 各來源一起查；有的失敗時其他照常顯示，失敗的列在上方
async function load() {
  isLoading.value = true
  errors.value = []
  const outcomes = await Promise.allSettled(sources.value.map((s) => s.load()))
  const next = {}
  outcomes.forEach((outcome, i) => {
    const source = sources.value[i]
    if (outcome.status === 'fulfilled') next[source.key] = outcome.value
    else
      errors.value.push({ key: source.key, label: source.label, message: outcome.reason?.message })
  })
  results.value = next
  isLoading.value = false
  await nextTick()
  updateActive()
}

function selectDate(date) {
  selected.value = date
  month.value = date.slice(0, 7)
}

function selectMonth(value) {
  month.value = value
  selected.value = `${value}-01`
}

// ---- 區塊跳轉：捲動時標出目前看到哪一塊 ----
const workPane = ref(null)
const activeSection = ref('')

function updateActive() {
  const pane = workPane.value
  if (!pane) return
  const nodes = [...pane.querySelectorAll('[data-section]')]
  const top = pane.getBoundingClientRect().top
  let chosen = nodes[0]
  for (const node of nodes) if (node.getBoundingClientRect().top <= top + 40) chosen = node
  const scrollable = pane.scrollHeight > pane.clientHeight + 3
  if (scrollable && pane.scrollTop + pane.clientHeight >= pane.scrollHeight - 3) {
    chosen = nodes.at(-1)
  }
  activeSection.value = chosen?.dataset.section ?? ''
}

async function jump(id) {
  mobileView.value = 'work'
  await nextTick()
  const pane = workPane.value
  const section = pane?.querySelector(`[data-section="${id}"]`)
  if (!section) return
  pane.scrollTop += section.getBoundingClientRect().top - pane.getBoundingClientRect().top - 16
  section.querySelector('h2')?.focus({ preventScroll: true })
  activeSection.value = id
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
        <strong>部分資料沒有載入，工作與事件可能不完整。</strong>
        <p v-for="e in errors" :key="e.key">{{ e.label }}：{{ e.message }}</p>
      </div>
      <button type="button" class="btn" @click="load">重新載入</button>
    </section>

    <div class="mobile-tabs" role="group" aria-label="工作台檢視">
      <button type="button" :aria-pressed="mobileView === 'work'" @click="mobileView = 'work'">
        工作清單
      </button>
      <button
        type="button"
        :aria-pressed="mobileView === 'calendar'"
        @click="mobileView = 'calendar'"
      >
        日曆與事件
      </button>
    </div>

    <div class="body" :data-view="mobileView" :aria-busy="isLoading">
      <div class="center">
        <nav class="section-nav" aria-label="工作區塊跳轉">
          <button
            v-for="section in work.sections"
            :key="section.id"
            type="button"
            :aria-current="activeSection === section.id ? 'true' : undefined"
            @click="jump(section.id)"
          >
            {{ section.title }} <span class="mono">{{ section.total }}</span>
          </button>
        </nav>
        <div
          ref="workPane"
          class="work-scroll"
          tabindex="0"
          role="region"
          aria-label="工作清單，可上下捲動"
          @scroll.passive="updateActive"
        >
          <p v-if="isLoading" class="empty" role="status">正在載入工作與事件…</p>
          <div v-else-if="!work.sections.length" class="empty">
            <h2>{{ errors.length ? '資料沒有完整載入' : '目前沒有待處理的工作' }}</h2>
            <p>
              {{
                errors.length
                  ? '請重新載入查看工作清單。'
                  : sources.length
                    ? '有新的待辦或排定事件時，會顯示在這裡。'
                    : '目前帳號沒有可以查看的營運工作。'
              }}
            </p>
          </div>
          <section
            v-for="section in work.sections"
            :key="section.id"
            class="card section"
            :data-section="section.id"
            :aria-labelledby="`wb-${section.id}`"
          >
            <header>
              <AppIcon :name="section.icon" :size="20" />
              <h2 :id="`wb-${section.id}`" tabindex="-1">{{ section.title }}</h2>
              <span class="count mono">{{ section.total }}</span>
            </header>
            <ul class="list">
              <li v-for="item in section.rows" :key="item.key">
                <WorkbenchRow :item="item" />
              </li>
            </ul>
            <footer>
              <span>顯示 {{ section.rows.length }} 筆，共 {{ section.total }} 筆</span>
              <RouterLink v-if="section.to" :to="section.to" class="all-link">
                查看全部<AppIcon name="chevronRight" :size="14" />
              </RouterLink>
            </footer>
          </section>
        </div>
      </div>

      <aside class="agenda" aria-label="日曆與事件">
        <WorkbenchCalendar
          :month="month"
          :selected="selected"
          :today="today"
          :events="work.events"
          @select="selectDate"
          @month="selectMonth"
        />
        <section class="card agenda-section" aria-labelledby="wb-selected-title">
          <header>
            <AppIcon name="list" :size="19" />
            <h2 id="wb-selected-title">當日事件</h2>
            <span v-if="!isLoading" class="count mono">{{ selectedEvents.length }}</span>
          </header>
          <p class="period">{{ selected === today ? '今天・' : '' }}{{ dateLabel(selected) }}</p>
          <p v-if="isLoading" class="agenda-empty">載入中…</p>
          <ul v-else-if="selectedEvents.length" class="event-list">
            <li v-for="item in selectedEvents" :key="item.key">
              <WorkbenchRow :item="item" event />
            </li>
          </ul>
          <p v-else class="agenda-empty">這一天沒有排定的事件。</p>
        </section>
        <section class="card agenda-section" aria-labelledby="wb-upcoming-title">
          <header>
            <AppIcon name="clock" :size="19" />
            <h2 id="wb-upcoming-title">即將到來</h2>
            <span v-if="!isLoading" class="count mono">{{ upcoming.length }}</span>
          </header>
          <p class="period">明天起 7 天</p>
          <p v-if="isLoading" class="agenda-empty">載入中…</p>
          <template v-else>
            <div v-for="day in upcomingDays" :key="day" class="upcoming-day">
              <h3>{{ dateLabel(day) }}</h3>
              <ul class="event-list">
                <li v-for="item in upcoming.filter((e) => e.date === day)" :key="item.key">
                  <WorkbenchRow :item="item" event />
                </li>
              </ul>
            </div>
            <p v-if="!upcoming.length" class="agenda-empty">接下來 7 天沒有排定的事件。</p>
          </template>
        </section>
        <p class="note">日曆只列各區塊目前顯示的單據；完整資料請看各清單。</p>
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
  align-items: flex-end;
  flex-wrap: wrap;
  gap: 6px 16px;
  min-height: var(--bar-h);
  margin-bottom: 14px;
  padding: 4px var(--tools-w) 0 4px;
}

.page-head h1 {
  font-size: 22px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--accent-strong);
}

.page-head time {
  padding-bottom: 5px;
  font-size: 13px;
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
  font-size: 12px;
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
  grid-template-columns: minmax(0, 1fr) 350px;
  gap: 24px;
  min-height: 0;
}

.center {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}

.section-nav {
  display: flex;
  flex: none;
  gap: 4px;
  min-height: 44px;
  padding: 0 2px 10px;
  overflow: auto;
  border-bottom: 1px solid var(--line);
  white-space: nowrap;
}

.section-nav button {
  flex: none;
  padding: 8px 11px;
  border: 0;
  border-radius: var(--r-xs);
  background: transparent;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-3);
}

.section-nav button[aria-current='true'] {
  background: var(--accent-soft);
  font-weight: 600;
  color: var(--accent-strong);
}

.section-nav button span {
  margin-left: 4px;
  font-size: 12px;
}

.work-scroll {
  flex: 1;
  min-height: 0;
  padding: 18px 8px 18px 0;
  overflow: auto;
  overscroll-behavior: contain;
}

.section + .section {
  margin-top: 20px;
}

.section > header,
.agenda-section > header {
  display: flex;
  align-items: center;
  gap: 9px;
  color: var(--accent-strong);
}

.section > header {
  min-height: 64px;
  padding: 16px 18px;
  border-bottom: 1px solid var(--line-soft);
}

.section h2,
.agenda-section h2 {
  font-size: 18px;
  font-weight: 600;
  line-height: 1.5;
}

.agenda-section h2 {
  font-size: 17px;
}

.count {
  min-width: 26px;
  padding: 2px 8px;
  border-radius: 5px;
  background: var(--warning-soft);
  font-size: 13px;
  font-weight: 600;
  text-align: center;
  color: var(--due);
}

.list {
  margin: 0;
  padding: 0 12px;
  list-style: none;
}

.list > li + li,
.event-list > li + li {
  border-top: 1px solid var(--line-soft);
}

.section > footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 18px;
  border-top: 1px solid var(--line-soft);
  font-size: 12px;
  color: var(--ink-3);
}

.all-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.all-link:hover {
  text-decoration: underline;
}

.empty {
  padding: 36px 20px;
  font-size: 13px;
  color: var(--ink-3);
}

.empty h2 {
  margin-bottom: 8px;
  font-size: 18px;
  font-weight: 600;
  color: var(--ink);
}

.agenda {
  min-height: 0;
  margin-top: 43px;
  padding-right: 4px;
  overflow: auto;
  overscroll-behavior: contain;
}

.agenda-section {
  margin-top: 16px;
  padding: 16px;
}

.period {
  margin: 4px 0 12px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--ink-3);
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
  font-size: 12px;
  line-height: 1.8;
  color: var(--ink-3);
}

.upcoming-day + .upcoming-day {
  margin-top: 16px;
}

.upcoming-day h3 {
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
}

.note {
  margin: 12px 4px 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--ink-3);
}

/* 捲軸平常隱藏，滑鼠移到那一塊或鍵盤停在裡面時才淡淡出現 */
.work-scroll,
.agenda {
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}

.work-scroll:is(:hover, :focus-within),
.agenda:is(:hover, :focus-within) {
  scrollbar-color: var(--control-line) transparent;
}

.work-scroll::-webkit-scrollbar,
.agenda::-webkit-scrollbar {
  width: 6px;
}

.work-scroll::-webkit-scrollbar-thumb,
.agenda::-webkit-scrollbar-thumb {
  border-radius: 3px;
  background: transparent;
}

.work-scroll:is(:hover, :focus-within)::-webkit-scrollbar-thumb,
.agenda:is(:hover, :focus-within)::-webkit-scrollbar-thumb {
  background: var(--control-line);
}

.workbench :is(button, a, [tabindex]):focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}

@media (min-width: 1700px) {
  .body {
    grid-template-columns: minmax(0, 1fr) 380px;
  }
}

@media (max-width: 1250px) {
  .body {
    grid-template-columns: minmax(0, 1fr) 320px;
    gap: 18px;
  }

  .list {
    padding-inline: 6px;
  }
}

/* 窄螢幕：工作清單與日曆切換顯示，整頁正常往下捲 */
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
    font-size: 13px;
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
  .body[data-view='calendar'] .center {
    display: none;
  }

  .work-scroll,
  .agenda {
    overflow: visible;
  }

  .agenda {
    max-width: 600px;
    margin: 0 auto;
  }
}

@media (max-width: 700px) {
  .section > header {
    min-height: 60px;
    padding: 14px;
  }

  .section h2 {
    font-size: 17px;
  }
}
</style>
