<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { fetchOperationalSummaries, generateOperationalSummary } from '@/api/operationalSummaries'
import StatusTag from '@/components/StatusTag.vue'
import OperationalSummaryContent from '@/components/operationalSummaries/OperationalSummaryContent.vue'
import { SUMMARY_STATUS } from '@/config/analytics'
import { useOperationalSummary } from '@/composables/useOperationalSummary'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

// 營運儀表板的「營運摘要」分頁（AI-01）：左邊是歷史紀錄（新到舊、後端分頁），右邊是選中那份的完整內容。
// 「產生摘要」在歷史紀錄標題的右邊，用儀表板目前選的期間；失敗的摘要可以用同一段期間重新產生。
// 選中哪一份記在網址的 ?id=，從營運總覽的「查看完整摘要」連過來會直接打開那一份。
defineProps({
  params: { type: Object, default: () => ({}) }, // 送給後端的 { from, to }；不帶時是本月至今
})

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const canGenerate = computed(() => authStore.hasPermission('AI_SUMMARY_GENERATE'))

const PAGE_SIZE = 20
const list = ref([])
const page = ref(0)
const totalPages = ref(0)
const isListLoading = ref(true)
const listError = ref('')

const selectedId = computed(() => Number(route.query.id) || list.value[0]?.id || null)
const detail = useOperationalSummary({ onSettled: refreshList })

async function loadPage(n) {
  isListLoading.value = n === 0
  listError.value = ''
  try {
    const result = await fetchOperationalSummaries({ page: n, size: PAGE_SIZE })
    list.value = n === 0 ? result.content : [...list.value, ...result.content]
    page.value = result.page
    totalPages.value = result.totalPages
  } catch (e) {
    listError.value = e.message
  } finally {
    isListLoading.value = false
  }
}

// 產生中的摘要完成或失敗後，重新取第一頁更新狀態與第一句
function refreshList() {
  loadPage(0)
}

function select(id) {
  router.replace({ query: { ...route.query, id } })
}

// 網址有 ?id= 時一開始就查；沒有時等清單回來，預設看最新一份
watch(selectedId, (id) => id && detail.load(id), { immediate: true })

// 產生新的摘要：用儀表板目前的期間；重新產生失敗的那份：用它原本的期間
const isSubmitting = ref(false)
const generateError = ref('')
const hasGenerating = computed(() => list.value.some((s) => s.status === 'GENERATING'))
async function generate(params) {
  isSubmitting.value = true
  generateError.value = ''
  try {
    const created = await generateOperationalSummary(params)
    list.value = [created, ...list.value]
    select(created.id)
    detail.watchGenerating(created)
  } catch (e) {
    generateError.value = e.message
  } finally {
    isSubmitting.value = false
  }
}
function regenerate() {
  const failed = detail.summary.value
  generate({ from: failed.from, to: failed.to })
}

// 白底卡片的高度：從卡片上緣填到視窗底部，左右兩欄各自捲動
const layout = ref(null)
function fitHeight() {
  const el = layout.value
  if (!el) return
  const top = el.getBoundingClientRect().top + window.scrollY
  el.style.height = `max(480px, calc(100vh - ${Math.round(top)}px - 14px))`
}

onMounted(() => {
  loadPage(0)
  fitHeight()
  window.addEventListener('resize', fitHeight)
})
onBeforeUnmount(() => window.removeEventListener('resize', fitHeight))
</script>

<template>
  <div ref="layout" class="card layout">
    <aside class="history" aria-labelledby="history-heading">
      <div class="history-head">
        <h2 id="history-heading">歷史紀錄</h2>
        <el-button
          v-if="canGenerate"
          type="primary"
          size="small"
          :loading="isSubmitting"
          :disabled="hasGenerating"
          @click="generate(params)"
        >
          產生摘要
        </el-button>
      </div>
      <div v-if="isListLoading" class="ana-state" role="status">載入中…</div>
      <div v-else-if="listError" class="ana-state ana-error" role="alert">
        <p>{{ listError }}</p>
        <button type="button" class="btn" @click="loadPage(0)">重新載入</button>
      </div>
      <p v-else-if="!list.length" class="empty">
        還沒有營運摘要。按「產生摘要」，會依上方選的期間整理營運重點。
      </p>
      <ul v-else class="items">
        <li v-for="s in list" :key="s.id">
          <button
            type="button"
            class="item"
            :aria-current="s.id === selectedId ? 'true' : undefined"
            @click="select(s.id)"
          >
            <span class="item-top">
              <span class="mono">{{ formatDateTime(s.requestedAt) }}</span>
              <StatusTag v-bind="SUMMARY_STATUS[s.status]" />
            </span>
            <span class="item-period mono">{{ s.from }}～{{ s.to }}</span>
            <span v-if="s.headline" class="item-headline">{{ s.headline }}</span>
            <span class="item-by">{{ s.requestedBy?.name }}</span>
          </button>
        </li>
      </ul>
      <button
        v-if="page + 1 < totalPages"
        type="button"
        class="ana-text-btn load-more"
        @click="loadPage(page + 1)"
      >
        載入更多
      </button>
    </aside>

    <section class="detail" aria-label="摘要內容">
      <p v-if="generateError" class="error-text" role="alert">{{ generateError }}</p>
      <div v-if="!selectedId && !isListLoading" class="ana-state">選一份摘要來看內容。</div>
      <div v-else-if="detail.error.value" class="ana-state ana-error" role="alert">
        <p>{{ detail.error.value }}</p>
        <button type="button" class="btn" @click="detail.load(selectedId)">重新載入</button>
      </div>
      <div
        v-else-if="detail.isLoading.value || !detail.summary.value"
        class="ana-state"
        role="status"
      >
        載入中…
      </div>
      <OperationalSummaryContent
        v-else
        :summary="detail.summary.value"
        :can-regenerate="canGenerate"
        :is-submitting="isSubmitting"
        @regenerate="regenerate"
      />
    </section>
  </div>
</template>

<style scoped>
.layout {
  display: grid;
  grid-template-columns: 320px minmax(0, 1fr);
}

.history,
.detail {
  min-height: 0;
  padding: 16px 18px;
  overflow: auto;
  overscroll-behavior: contain;
}

/* 左右兩欄之間的灰線 */
.history {
  border-right: 1px solid var(--line);
}

.detail {
  padding-inline: 24px;
}

/* 標題列：歷史紀錄在左、產生摘要在右，下方灰線 */
.history-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin: 0 -18px 8px;
  padding: 0 18px 12px;
  border-bottom: 1px solid var(--line);
}

.history h2 {
  font-size: 16px;
  font-weight: 700;
  color: var(--ink);
}

.empty {
  font-size: 13px;
  line-height: 1.7;
  color: var(--ink-3);
}

.items {
  margin: 0;
  padding: 0;
  list-style: none;
}

.items > li + li {
  border-top: 1px solid var(--line-soft);
}

.item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  padding: 10px 8px;
  border: 0;
  border-radius: var(--r-sm);
  background: none;
  text-align: left;
  color: var(--ink);
}

.item:hover {
  background: var(--subtle);
}

.item[aria-current='true'] {
  background: var(--accent-soft);
}

.item-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
}

.item-period,
.item-by {
  font-size: 12px;
  color: var(--ink-3);
}

.item-headline {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink-2);
}

.load-more {
  margin-top: 8px;
}

.error-text {
  margin-bottom: 8px;
  font-size: 13px;
  color: var(--danger);
}

@media (max-width: 900px) {
  .layout {
    height: auto !important;
  }

  .layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .history,
  .detail {
    overflow: visible;
  }

  .history {
    border-right: 0;
    border-bottom: 1px solid var(--line);
  }
}
</style>
