<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import AppIcon from './AppIcon.vue'
import ListPageTools from './ListPageTools.vue'
import StatusTag from './StatusTag.vue'
import RowMenu from './RowMenu.vue'
import SegProgress from './SegProgress.vue'
import { useAsync } from '@/composables/useAsync'
import { statusOf } from '@/config/status'
import { useAppStore } from '@/stores/app'
import { formatMoney, pad2 } from '@/utils/format'

// 共用清單頁（shared 層）。各模組傳入自己的 config 與 load 函式，這個元件不知道任何模組。
// config：title、searchPlaceholder、primaryAction、statusMap、tabs、columns、rowAction
// 新增按鈕放在卡片右上，和清單內搜尋同一排
// 進入詳情：點第一個 doc 欄（編號）。有 rowLink(row) 就是真的連結；還沒有詳情頁的先發出 open-row。
// 操作欄只放真正的動作（例如出貨過帳）；沒有 rowAction 就不顯示操作欄。rowAction 回傳 null 代表這列沒有動作。
// rowMenu(row) 回傳「⋯」選單項目 [{ key, label, icon?, danger? }]，選了會發出 menu-select(key, row)。
// rowAction 可以是字串（每列一樣），或函式 row => ({ label, primary })（依資料列狀態不同）
// 欄位型別：doc、text、mono、date、money、num、status、flags、progress、tag、warning
// 篩選分頁可設 groupStart：從這個分頁開始是新的一組，前面會畫分隔線。tabs 可以是空陣列（不分頁籤）。
// doc 欄可設 plainFont：連結用一般字體，適合中文名稱（預設是等寬字，適合編號）。
// rowKey(row) 是這一列的唯一值；同一筆資料拆成多列時才需要，沒有就用 row.id。
// 每個欄位都要設 width：欄位從左邊依序排，多出來的寬度留白在狀態、警示的前面，狀態與操作固定在最右邊。
// 同類的欄位各清單用同樣的寬度（編號 156px、名稱 250px、日期 126px、金額 136px、狀態 100px）。sub 是第二行小字，太長會顯示「…」，滑過看全文。
// 欄位可設 tone(row) 回傳 danger 或 warning，這一格的字改成紅色或橘色（例如到期日）。
//
// 兩種清單：
// - 一般（預設）：load() 一次取回，分頁籤用 filter(row)、搜尋比對整列文字，都在前端處理。
// - 後端分頁（config.paged）：分頁、搜尋、狀態都交給後端。load({ page, size, keyword, status }) 回傳後端分頁結果；
//   分頁籤設 status（一個分頁籤一個狀態，沒有 status 就是全部）；不是狀態的條件放 params（例如 { dueStatus }）。分頁籤的筆數各查一次 size=1 取 totalElements，
//   查筆數用 count（沒給就用 load）；load 會另外查其他資料時，傳只查清單的 count 比較省。
//   config.sortFields [{ label, key, asc, desc }] 會在右上顯示兩個排序下拉選單：依什麼排、順序（asc、desc 是
//   兩種順序的文字，例如「早→晚」）；config.defaultSort { key, direction } 是預設。load 多收到後端的 sort
//   （例如 "poNumber,asc"），整份資料由後端排序。後端不能搜尋時設 noSearch，不顯示搜尋框。
//   顯示欄位與後端排序欄位不同時，sortFields 可設 apiKey。
//
// 新版面（config.modern）：狀態篩選改成底線分頁籤；清單卡片至少撐滿畫面高度，資料少時分頁列也固定在下方。
// - sortPlacement: 'header'：不用排序下拉選單，改成點欄位標題排序（只有 sortFields 列出的欄位可以點）。
//   沒設 defaultSort 時用後端的預設排序（例如後端依沒顯示成欄位的下單日排）。
// - directActions：rowMenu 的項目直接排成圖示按鈕，不收進「⋯」選單。
// - minTableWidth：表格最小寬度，畫面太窄時左右捲動。
// - actionsSpace：沒有操作欄時，右邊預留的寬度（預設 100px）。
// - keepPaginationVisible：沒有資料時也顯示分頁列；paginationUnit：總數的單位，例如「個客戶料號」。
// - countFooter：不分頁的清單在底部也放一列（灰線＋筆數），清單在卡片裡往下捲，不會貼著卡片底部。
const props = defineProps({
  config: { type: Object, required: true },
  load: { type: Function, required: true },
  count: { type: Function, default: null },
})

const emit = defineEmits(['primary', 'row-action', 'open-row', 'menu-select'])
const appStore = useAppStore()

const PAGE_SIZE = 20 // 後端預設一頁 20 筆
const activeTabIndex = ref(0)
const searchKeyword = ref('')
const appliedKeyword = ref('') // 停止輸入後才送給後端的關鍵字
const currentPage = ref(1) // 畫面從 1 開始，後端從 0 開始
const tabCounts = ref([])
// 點標題排序（sortPlacement: 'header'）沒有 defaultSort 時先不帶 sort，用後端的預設排序，等使用者點了標題才換
const sortKey = ref(
  props.config.defaultSort?.key ??
    (props.config.sortPlacement === 'header' ? null : props.config.sortFields?.[0]?.key),
)
const sortDirection = ref(props.config.defaultSort?.direction ?? 'asc')
const sortField = computed(() => props.config.sortFields?.find((f) => f.key === sortKey.value))

const queryOf = (index, page, size) => ({
  page,
  size,
  keyword: appliedKeyword.value || undefined,
  status: props.config.tabs[index]?.status,
  ...props.config.tabs[index]?.params,
  sort: sortField.value
    ? `${sortField.value.apiKey ?? sortKey.value},${sortDirection.value}`
    : undefined,
})

const {
  data,
  isLoading,
  error,
  reload: reloadRows,
} = useAsync(async () => {
  const page = props.config.paged
    ? await props.load(queryOf(activeTabIndex.value, currentPage.value - 1, PAGE_SIZE))
    : await props.load()
  appStore.markSynced()
  return page
})
const allRows = computed(() => data.value?.content ?? [])
const totalElements = computed(() => data.value?.totalElements ?? 0)

async function loadCounts() {
  if (!props.config.paged) return
  const count = props.count ?? props.load
  try {
    const pages = await Promise.all(props.config.tabs.map((_, i) => count(queryOf(i, 0, 1))))
    tabCounts.value = pages.map((p) => p.totalElements)
  } catch {
    tabCounts.value = [] // 筆數查不到不影響清單本身
  }
}
loadCounts()

function reload() {
  reloadRows()
  loadCounts()
}

// 操作後這一頁空了（例如最後一筆被送審移到別的分頁籤），退回最後一頁
watch(data, (page) => {
  if (!props.config.paged || !page || page.content.length || currentPage.value === 1) return
  currentPage.value = Math.max(page.totalPages, 1)
  reloadRows()
})

function selectTab(index) {
  activeTabIndex.value = index
  if (!props.config.paged) return
  currentPage.value = 1
  reloadRows()
}

function changePage(page) {
  currentPage.value = page
  reloadRows()
}

// 換排序：整份資料由後端重新排，回到第一頁
function resort() {
  currentPage.value = 1
  reloadRows()
}

function changeSortKey(key) {
  sortKey.value = key
  resort()
}

function changeSortDirection(direction) {
  sortDirection.value = direction
  resort()
}

function isHeaderSortable(column) {
  return (
    props.config.paged &&
    props.config.sortPlacement === 'header' &&
    props.config.sortFields?.some((field) => field.key === column.key)
  )
}

function toggleHeaderSort(key) {
  sortDirection.value = sortKey.value === key && sortDirection.value === 'asc' ? 'desc' : 'asc'
  sortKey.value = key
  resort()
}

// 後端搜尋：停止輸入 300 毫秒後才查詢，回到第一頁，分頁籤筆數也跟著搜尋結果
let searchTimer = null
watch(searchKeyword, (value) => {
  if (!props.config.paged) return
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    appliedKeyword.value = value.trim()
    currentPage.value = 1
    reload()
  }, 300)
})
onBeforeUnmount(() => clearTimeout(searchTimer))

function tabRows(index) {
  const t = props.config.tabs[index]
  return t?.filter ? allRows.value.filter(t.filter) : allRows.value
}

const tabCount = (index) => (props.config.paged ? tabCounts.value[index] : tabRows(index).length)

// 分頁籤筆數的顏色：跟清單裡的狀態標籤同色（StatusTag 的 tone）；
// 不是用狀態篩選的分頁籤（例如應收的逾期）可以在設定裡直接給 tone；「全部」與其他一律中性
const tabTone = (t) =>
  t.tone ?? (t.status ? statusOf(props.config.statusMap, t.status).tone : 'neutral')

const rows = computed(() => {
  if (props.config.paged) return allRows.value
  const kw = searchKeyword.value.trim().toLowerCase()
  const base = tabRows(activeTabIndex.value)
  if (!kw) return base
  return base.filter((r) =>
    Object.values(r).some((v) => typeof v === 'string' && v.toLowerCase().includes(kw)),
  )
})

const isNumeric = (c) => ['money', 'num'].includes(c.type) || c.align === 'right'
// 靠右的欄位：數字，以及狀態、警示（各清單的標籤最後一個字對齊在同一條線上）
const RIGHT_TYPES = ['status', 'flags']
const isRightAligned = (c) => isNumeric(c) || RIGHT_TYPES.includes(c.type)

// 欄寬：照各欄的 width（table-layout: fixed），操作欄固定寬度。
const linkColumnKey = computed(() => props.config.columns.find((c) => c.type === 'doc')?.key)
const hasActions = computed(() => Boolean(props.config.rowAction || props.config.rowMenu))
const hasMenuOnly = computed(() => Boolean(props.config.rowMenu && !props.config.rowAction))
// 欄位的間距：設定的 width 是 1440px 螢幕的寬度，螢幕更寬時每個間距再拉開一點（1710px 約多 51px，最多 75px），
// 各清單的間距才會一致。第一欄（編號）固定不變，第二欄在每一頁都從同一個位置開始。
// 間距要加在哪一欄看對齊：兩欄都靠左加在左邊那欄，後一欄靠右加在後一欄（靠左接靠右本來就比較空，加一半）。
// 已經另外調好的欄位設 grow: false。
const GAP_RATE = 0.19
const GAP_MAX = 75
const ACTIONS_WIDTH = '100px' // 同 .actions-col.direct 的寬度
function withGap(list) {
  const rate = list.map(() => 0)
  for (let i = 1; i < list.length - 1; i += 1) {
    const nextIsRight = isRightAligned(list[i + 1])
    if (nextIsRight) rate[i + 1] += isRightAligned(list[i]) ? 1 : 0.5
    else rate[i] += 1
  }
  return list.map((c, i) => {
    if (!rate[i] || c.grow === false || !c.width) return c
    const grown = `clamp(0px, (100vw - 1440px) * ${GAP_RATE * rate[i]}, ${GAP_MAX * rate[i]}px)`
    return { ...c, width: `calc(${c.width} + ${grown})` }
  })
}

// 在靠右的狀態、警示前面插一個空白欄，由它吃掉多出來的寬度；沒有這兩種欄位就放在最後
const columns = computed(() => {
  const all = props.config.columns
  const index = all.findIndex((c) => RIGHT_TYPES.includes(c.type))
  const at = index < 0 ? all.length : index
  const list = [...withGap(all.slice(0, at)), { key: 'spacer', type: 'spacer' }, ...all.slice(at)]
  // 沒有操作欄的清單，右邊留一樣寬的空白，狀態才會和其他清單對齊在同一條線上
  if (index >= 0 && !hasActions.value) {
    list.push({
      key: 'actions-space',
      type: 'spacer',
      width: props.config.actionsSpace ?? ACTIONS_WIDTH,
    })
  }
  return list
})
const columnCount = computed(() => columns.value.length + (hasActions.value ? 1 : 0))

function rowActionOf(row) {
  const action = props.config.rowAction
  if (!action) return null
  if (typeof action === 'function') return action(row)
  return { label: action, primary: props.config.rowActionPrimary }
}

// 讓父元件在送出命令後可以重新載入清單
defineExpose({ reload })
</script>

<template>
  <div class="page static" :class="{ 'modern-list': config.modern }">
    <header class="page-head">
      <div>
        <h1>{{ config.title }}</h1>
      </div>
    </header>

    <section class="card">
      <!-- 沒有分頁籤、搜尋框與新增按鈕時也保留這一列，和其他清單一樣高 -->
      <div class="card-head">
        <div class="tabs" role="group" aria-label="篩選">
          <button
            v-for="(t, i) in config.tabs"
            :key="t.label"
            type="button"
            class="chip"
            :class="[{ 'group-start': t.groupStart }, `tone-${tabTone(t)}`]"
            :aria-pressed="activeTabIndex === i"
            @click="selectTab(i)"
          >
            {{ t.label }}
            <span v-if="tabCount(i) != null">{{
              config.modern ? tabCount(i) : pad2(tabCount(i))
            }}</span>
          </button>
        </div>
        <ListPageTools
          v-model:search-keyword="searchKeyword"
          :config="config"
          :sort-key="sortKey"
          :sort-direction="sortDirection"
          :sort-field="sortField"
          @primary="emit('primary')"
          @sort-key-change="changeSortKey"
          @sort-direction-change="changeSortDirection"
        />
      </div>

      <div v-if="error" class="state error" role="alert">
        <AppIcon name="alert" :size="22" />
        <div>
          <b>{{ error.message }}</b>
        </div>
        <button type="button" class="btn" @click="reload">
          重新載入<span class="arrow" aria-hidden="true">↻</span>
        </button>
      </div>

      <div
        v-else
        class="table-wrap"
        :class="{ reloading: isLoading && allRows.length, filled: allRows.length > 0 }"
        :aria-busy="isLoading"
      >
        <table
          class="table"
          :style="config.minTableWidth ? { minWidth: config.minTableWidth } : null"
        >
          <caption class="sr-only">
            {{
              config.title
            }}清單
          </caption>
          <thead>
            <tr>
              <th
                v-for="c in columns"
                :key="c.key"
                scope="col"
                :class="{
                  'text-right': isRightAligned(c),
                  'status-col': c.type === 'status',
                  spacer: c.type === 'spacer',
                }"
                :aria-hidden="c.type === 'spacer' || undefined"
                :style="c.width ? { width: c.width } : null"
                :aria-sort="
                  isHeaderSortable(c)
                    ? sortKey === c.key
                      ? sortDirection === 'asc'
                        ? 'ascending'
                        : 'descending'
                      : 'none'
                    : undefined
                "
              >
                <button
                  v-if="isHeaderSortable(c)"
                  type="button"
                  class="column-sort"
                  :aria-label="`${c.label}，切換為${sortKey === c.key && sortDirection === 'asc' ? '遞減' : '遞增'}排序`"
                  @click="toggleHeaderSort(c.key)"
                >
                  {{ c.label }}
                  <span class="sort-arrows" aria-hidden="true">
                    <i :class="{ selected: sortKey === c.key && sortDirection === 'asc' }"></i>
                    <i :class="{ selected: sortKey === c.key && sortDirection === 'desc' }"></i>
                  </span>
                </button>
                <template v-else>{{ c.label }}</template>
              </th>
              <th
                v-if="hasActions"
                scope="col"
                class="actions-col text-right"
                :class="{
                  'menu-only': hasMenuOnly && !config.directActions,
                  direct: hasMenuOnly && config.directActions,
                }"
              >
                <span :class="{ 'sr-only': hasMenuOnly && !config.directActions }">操作</span>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="isLoading && !allRows.length">
              <td :colspan="columnCount" class="state loading-hint">載入中…</td>
            </tr>
            <tr v-for="row in rows" :key="config.rowKey ? config.rowKey(row) : row.id">
              <td
                v-for="c in columns"
                :key="c.key"
                :class="{
                  num: ['money', 'num'].includes(c.type),
                  date: c.type === 'date',
                  'text-right': c.align === 'right' || RIGHT_TYPES.includes(c.type),
                  mono: c.type === 'mono' || c.mono,
                  spacer: c.type === 'spacer',
                  [`tone-${c.tone?.(row)}`]: c.tone?.(row),
                }"
              >
                <template v-if="c.type === 'doc'">
                  <template v-if="c.key === linkColumnKey">
                    <RouterLink
                      v-if="config.rowLink"
                      :to="config.rowLink(row)"
                      class="doc-id doc-link"
                      :class="{ 'plain-font': c.plainFont }"
                    >
                      {{ row[c.key] }}
                    </RouterLink>
                    <button
                      v-else
                      type="button"
                      class="doc-id doc-link"
                      @click="emit('open-row', row)"
                    >
                      {{ row[c.key] }}
                    </button>
                  </template>
                  <div v-else class="doc-id">{{ row[c.key] }}</div>
                  <div v-if="c.sub" class="sub ellipsis" :title="row[c.sub]">
                    {{ row[c.sub] }}
                  </div>
                </template>
                <StatusTag
                  v-else-if="c.type === 'status'"
                  :map="c.map || config.statusMap"
                  :code="row[c.key]"
                />
                <div v-else-if="c.type === 'flags'" class="flags">
                  <StatusTag v-for="f in row[c.key]" :key="f" map="flag" :code="f" />
                  <span v-if="!row[c.key].length" class="sub">—</span>
                </div>
                <template v-else-if="c.type === 'progress'">
                  <SegProgress v-if="row[c.key]" v-bind="row[c.key]" />
                  <span v-else class="sub">—</span>
                </template>
                <span v-else-if="c.type === 'tag'" class="type-tag">{{ row[c.key] }}</span>
                <template v-else-if="c.type === 'warning'">
                  <StatusTag v-if="row[c.key]" :label="row[c.key]" tone="danger" />
                  <span v-else class="sub">—</span>
                </template>
                <template v-else-if="c.type === 'money'">{{ formatMoney(row[c.key]) }}</template>
                <template v-else>
                  <div :title="c.sub ? row[c.key] : undefined">{{ row[c.key] }}</div>
                  <div v-if="c.sub" class="sub" :title="row[c.sub]">{{ row[c.sub] }}</div>
                </template>
              </td>
              <td v-if="hasActions" class="text-right">
                <button
                  v-if="rowActionOf(row)"
                  type="button"
                  class="btn"
                  :class="{ 'btn-primary': rowActionOf(row).primary }"
                  @click="emit('row-action', row)"
                >
                  {{ rowActionOf(row).label }}<span class="arrow" aria-hidden="true">↗</span>
                </button>
                <div v-if="config.directActions && config.rowMenu" class="direct-actions">
                  <el-tooltip
                    v-for="action in config.rowMenu(row)"
                    :key="action.key"
                    :content="action.label"
                  >
                    <button
                      type="button"
                      class="icon-btn"
                      :class="{ 'is-danger': action.danger }"
                      :aria-label="action.label"
                      @click="emit('menu-select', action.key, row)"
                    >
                      <AppIcon :name="action.icon" :size="18" />
                    </button>
                  </el-tooltip>
                </div>
                <RowMenu
                  v-else-if="config.rowMenu"
                  :items="config.rowMenu(row)"
                  :label="`${row[linkColumnKey] ?? ''} 的更多操作`"
                  @select="emit('menu-select', $event, row)"
                />
              </td>
            </tr>
            <tr v-if="!isLoading && !rows.length">
              <td :colspan="columnCount" class="state">
                <AppIcon name="list" :size="22" />
                <div>沒有符合條件的資料</div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="config.paged && !error && (totalElements || config.keepPaginationVisible)"
        class="pager"
      >
        <el-pagination
          :current-page="currentPage"
          :page-size="PAGE_SIZE"
          :total="totalElements"
          :layout="config.paginationUnit ? 'slot, prev, pager, next' : 'total, prev, pager, next'"
          :disabled="isLoading"
          @current-change="changePage"
        >
          <span v-if="config.paginationUnit" class="el-pagination__total">
            共 {{ totalElements }} {{ config.paginationUnit }}
          </span>
        </el-pagination>
      </div>
      <div v-else-if="config.countFooter && !error" class="pager count-footer">
        <span>共 {{ rows.length }} 筆</span>
      </div>
    </section>
  </div>
</template>

<style scoped>
.column-sort {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 0;
  border: 0;
  background: none;
  font: inherit;
  color: inherit;
  cursor: pointer;
}
.column-sort:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 4px;
}
.sort-arrows {
  display: grid;
  gap: 3px;
}
.sort-arrows i {
  width: 0;
  height: 0;
  border-inline: 3px solid transparent;
  border-bottom: 4px solid var(--ink-muted);
}
.sort-arrows i + i {
  transform: rotate(180deg);
}
.sort-arrows i.selected {
  border-bottom-color: var(--accent);
}
.page {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
  padding-top: 2px;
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

/* 沒有分頁籤、搜尋與按鈕時，這一列仍維持一排分頁籤的高度 */
.card > .card-head {
  min-height: 51px;
}

td.tone-danger {
  font-weight: 700;
  color: var(--danger);
}

td.tone-warning {
  font-weight: 700;
  color: var(--warning);
}

.tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.doc-id.plain-font {
  font-family: var(--font-sans);
}

.chip.group-start {
  position: relative;
  margin-left: 13px;
}

.chip.group-start::before {
  content: '';
  position: absolute;
  top: 3px;
  bottom: 3px;
  left: -11px;
  border-left: 1px solid var(--line);
}

.table-wrap {
  overflow-x: auto;
}

/* 欄寬照設定；內容太長時換行，不撐開欄位 */
.table {
  table-layout: fixed;
}

.table td {
  overflow-wrap: anywhere;
}

/* 第一次有資料時，資料列淡入 0.35 秒（外框和標題列已經在畫面上，不會閃） */
.table-wrap.filled tbody {
  animation: rows-in 0.35s ease-out;
}

@keyframes rows-in {
  from {
    opacity: 0;
  }

  to {
    opacity: 1;
  }
}

/* 換頁、排序、切分頁籤時舊資料先留著並變淡，新資料回來再恢復；版面不會跳。
   延遲 0.15 秒才變淡，資料很快回來時看不到閃爍 */
.table-wrap tbody {
  transition: opacity 0.15s ease-out;
}

.table-wrap.reloading tbody {
  opacity: 0.55;
  transition-delay: 0.15s;
}

/* 靠右的數字欄後面接靠左的欄位（例如金額接狀態）時，左邊多留 20px，免得數字和下一欄貼在一起；
   這一欄的設定寬度也多加了 20px，內容可用的寬度不變。
   狀態欄一律放在最後、靠右對齊，各清單的狀態標籤最後一個字切齊在同一個位置 */
.table th.text-right + th:not(.text-right),
.table td:is(.num, .text-right) + td:not(.num, .text-right) {
  padding-left: 34px;
}

/* 空白欄：不設寬度，吃掉剩下的空間；畫面窄時可以縮到 0 */
.table th.spacer,
.table td.spacer {
  padding: 0;
}

.ellipsis {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.table .actions-col {
  width: 150px;
}

.table .actions-col.menu-only {
  width: 64px;
}

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}

.flags {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 4px 10px;
}

.state {
  padding: 40px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

.state .icon {
  margin: 0 auto 6px;
}

.state.error {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  color: var(--danger);
  text-align: left;
}

.state.error .icon {
  margin: 0;
}

/* 排序：依什麼排、順序 兩個下拉選單 */

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 20px;
  border-top: 1px solid var(--line);
}

/* 新版面（config.modern）：狀態篩選是底線分頁籤；卡片撐滿畫面高度（100vh 扣掉版面上下各 14px 的邊界） */
.modern-list {
  min-height: calc(100vh - 28px);
}

.modern-list > .card {
  display: flex;
  flex: 1;
  flex-direction: column;
}

.modern-list .table-wrap {
  flex: 1;
}

/* 畫面夠大時整頁固定高度：只有表格在卡片裡捲動，欄位標題釘在上面、分頁列固定在卡片底部。
   畫面太窄（選單改到上方）或太矮時不固定，整頁一起捲。 */
@media (min-width: 901px) and (min-height: 600px) {
  .modern-list {
    height: calc(100vh - 28px);
  }

  .modern-list > .card {
    min-height: 0;
  }

  /* scrollbar-gutter：資料少、沒有捲軸時也留捲軸的寬度，各清單的狀態才會對齊。
     預留的那一條在表頭的高度也鋪上表頭底色和底線（表頭高 43.5px），右上角才不會缺一塊 */
  .modern-list .table-wrap {
    min-height: 0;
    overflow: auto;
    scrollbar-gutter: stable;
    background:
      linear-gradient(var(--line), var(--line)) 0 42.5px / 100% 1px no-repeat,
      linear-gradient(var(--subtle), var(--subtle)) 0 0 / 100% 43.5px no-repeat;
  }

  .modern-list .table thead th {
    position: sticky;
    top: 0;
    z-index: 1;
    background: var(--subtle);
  }
}

.modern-list .card > .card-head {
  flex-wrap: wrap;
  gap: 0 16px;
  min-height: 30px; /* 沒有分頁籤的清單，卡片上方留一點空白 */
  padding: 0 16px 0 20px;
}

/* 排序、搜尋、新增：放不下而換到第二行時仍然靠右 */
.modern-list .head-tools {
  flex-wrap: wrap;
  justify-content: flex-end;
  margin-left: auto;
  padding: 8px 0;
}

.modern-list .tabs {
  flex: 1 1 auto;
  flex-wrap: nowrap;
  gap: 26px;
  min-width: 0;
  overflow-x: auto;
}

.modern-list .chip {
  flex: none;
  gap: 8px;
  padding: 13px 0 11px;
  border: 0;
  border-bottom: 2px solid transparent;
  border-radius: 0;
  background: none;
  font-family: var(--font-sans);
  font-size: 15px;
  font-weight: 600;
  color: var(--ink-2);
}

.modern-list .chip {
  transition:
    background-color 0.12s ease-out,
    color 0.12s ease-out;
}

.modern-list .chip:hover {
  color: var(--accent-strong);
}

.modern-list .chip[aria-pressed='true'] {
  border-bottom-color: var(--accent);
  background: none;
  color: var(--accent-strong);
}

/* 分頁籤後面的筆數：小方塊，顏色跟著狀態 */
.modern-list .chip span {
  min-width: 24px;
  padding: 1px 6px;
  border-radius: var(--r-xs);
  background: var(--accent-soft);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 700;
  line-height: 1.6;
  text-align: center;
  color: var(--ink-2);
}

/* 筆數小方塊依分頁籤的色調上色，顏色同狀態標籤（StatusTag）：
   紅＝已退回、逾期；琥珀＝待核准、待確認、即將到期；綠＝啟用、已核准；藍＝進行中；深藍＝已結案；
   草稿藍＝草稿；灰＝「全部」、已取消、停用 */
.modern-list .chip.tone-danger span {
  background: var(--danger-soft);
  color: var(--danger);
}

.modern-list .chip.tone-warning span {
  background: var(--warning-soft);
  color: var(--warning);
}

.modern-list .chip.tone-success span {
  background: var(--success-soft);
  color: var(--success);
}

.modern-list .chip.tone-info span {
  background: var(--accent-soft);
  color: var(--accent);
}

.modern-list .chip.tone-strong span {
  background: color-mix(in srgb, var(--accent-strong) 12%, #fff);
  color: var(--accent-strong);
}

.modern-list .chip.tone-draft span {
  background: #e8eff7;
  color: #3b6a9a;
}

.modern-list .chip.tone-neutral span {
  background: #eef1f3;
  color: #5f7482;
}

.modern-list .chip.group-start {
  margin-left: 0;
}

.modern-list .chip.group-start::before {
  top: 14px;
  bottom: 12px;
  left: -13px;
}

/* 操作直接排成圖示按鈕 */
.direct-actions {
  display: flex;
  gap: 4px;
}

.direct-actions .icon-btn.is-danger {
  color: var(--danger);
}

.direct-actions .icon-btn.is-danger:hover {
  background: var(--danger-soft);
}

.modern-list .table .actions-col.direct {
  width: 100px;
  text-align: left;
}

/* 新版面的字：欄位名稱用一般字體、放大加粗；內文 15px，編號與日期的等寬字稍微加粗，第二行小字放大一點 */
.modern-list .table th {
  padding-block: 11px;
  font-family: var(--font-sans);
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: var(--ink-2);
}

.modern-list .table td {
  padding-block: 10px;
  border-bottom: 1px solid var(--line);
  font-size: 15px;
  line-height: 1.5;
}

/* 最後一列（包含只有一筆資料時）下面也畫線，和下方的空白分開 */
.modern-list .table tbody tr:last-child td {
  border-bottom: 1px solid var(--line);
}

/* 「載入中」和「沒有資料」那一列不是資料，不畫線 */
.modern-list .table tbody tr:last-child td.state {
  border-bottom: 0;
}

.modern-list .table th {
  border-bottom-color: var(--line);
}

.modern-list .table td.mono,
.modern-list .table td.num {
  font-size: 14.5px;
  font-weight: 500;
}

.modern-list .table .sub {
  margin-top: 2px;
  font-size: 13.5px;
}

.modern-list .table :deep(.status) {
  font-size: 13.5px;
}

.modern-list .pager :deep(.el-pagination) {
  --el-pagination-font-size: 15px;
}

.modern-list .table .status-col {
  width: 96px;
}

.modern-list .pager :deep(.el-pagination) {
  width: 100%;
}

.modern-list .pager :deep(.el-pagination__total) {
  margin-right: auto;
}

/* 不分頁的清單底部：只有筆數，靠左，高度同分頁列 */
.pager.count-footer {
  justify-content: flex-start;
  min-height: 57px;
  align-items: center;
  font-size: 14px;
  color: var(--ink-2);
}
</style>
