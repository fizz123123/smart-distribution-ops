<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { fetchOperationalSummaries, generateOperationalSummary } from '@/api/operationalSummaries'
import AppIcon from '@/components/AppIcon.vue'
import OperationalSummaryContent from '@/components/operationalSummaries/OperationalSummaryContent.vue'
import OperationalSummaryHistory from '@/components/operationalSummaries/OperationalSummaryHistory.vue'
import { lastViewedSummaries, useOperationalSummary } from '@/composables/useOperationalSummary'
import { useAuthStore } from '@/stores/auth'

// 營運儀表板的「營運摘要」分頁（AI-01）：左邊是選中那份的完整內容，右邊是摘要紀錄；窄螢幕的紀錄改成側邊面板。
// 沒有選中摘要時，左邊是「新增摘要」畫面：寫出儀表板選的本期，按「產生摘要」就用這段期間產生。
// 看完一份想再產生，按紀錄上方的「新增摘要」回到這個畫面（同營運助理的「新增對話」）。
// 摘要在背景產生（約 30～60 秒），產生中每 3 秒查一次直到完成或失敗（12 號文件 §10.2）。
// 每份摘要的期間在產生時就固定，不會跟著儀表板選的本期改變；選中哪一份記在網址的 ?id=。
// 剛登入時不顯示任何摘要，產生或點選一份之後，這次登入都記著它：切到別的分頁、離開儀表板再回來都還是那一份。
const props = defineProps({
  canGenerate: { type: Boolean, default: false }, // 有 AI_SUMMARY_GENERATE 才能新增、產生摘要
  params: { type: Object, default: () => ({}) }, // 送給後端的 { from, to }；本月累計時不帶
  period: { type: Array, default: null }, // 儀表板本期選擇器顯示的日期，例如 ['2026-12-01', '2026-12-09']
})

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

// ---- 摘要紀錄 ----
const PAGE_SIZE = 20
const list = ref([])
const page = ref(0)
const totalPages = ref(0)
const total = ref(0)
const isListLoading = ref(true)
const listError = ref('')

async function loadList(n = 0) {
  isListLoading.value = n === 0 && !list.value.length
  listError.value = ''
  try {
    const result = await fetchOperationalSummaries({ page: n, size: PAGE_SIZE })
    list.value = n === 0 ? result.content : [...list.value, ...result.content]
    page.value = result.page
    totalPages.value = result.totalPages
    total.value = result.totalElements
  } catch (e) {
    listError.value = e.message
  } finally {
    isListLoading.value = false
  }
}

// ---- 選中的摘要：網址有 ?id= 就看那份，沒有就看這次登入最後看的那份，都沒有時是新增摘要畫面 ----
const selectedId = ref(Number(route.query.id) || lastViewedSummaries.get(authStore.user) || null)
const detail = useOperationalSummary({ onSettled: () => loadList(0) })
watch(
  selectedId,
  (id) => {
    if (authStore.user) {
      if (id) lastViewedSummaries.set(authStore.user, id)
      else lastViewedSummaries.delete(authStore.user)
    }
    if (id) detail.load(id)
    else detail.stop()
  },
  { immediate: true },
)

// 換一份（或回到新增摘要畫面）時，同步改網址的 ?id=，重新整理才會停在同一份
function show(id) {
  selectedId.value = id
  const query = { ...route.query, id }
  if (!id) delete query.id
  router.replace({ query })
}

const historyOpen = ref(false)
function select(id) {
  historyOpen.value = false
  if (id !== selectedId.value) show(id)
}

function startNew() {
  historyOpen.value = false
  generateError.value = ''
  show(null)
}

// ---- 產生摘要：用儀表板選的本期 ----
// 失敗的摘要只留在紀錄裡（後端記下原因），要再試就再產生一份
const isSubmitting = ref(false)
const generateError = ref('')
const hasGenerating = computed(() => list.value.some((s) => s.status === 'GENERATING'))

async function generate() {
  isSubmitting.value = true
  generateError.value = ''
  try {
    const created = await generateOperationalSummary(props.params)
    list.value = [created, ...list.value]
    total.value += 1
    // 換到新的那份：selectedId 改變後由上面的 watch 查詢，產生中會自動每 3 秒再查
    show(created.id)
  } catch (e) {
    generateError.value = e.message
  } finally {
    isSubmitting.value = false
  }
}

// ---- 窄螢幕：摘要紀錄改成側邊面板 ----
const media = window.matchMedia('(max-width: 1100px)')
const compact = ref(media.matches)
function onMediaChange(event) {
  compact.value = event.matches
  historyOpen.value = false
}

onMounted(() => {
  loadList(0)
  media.addEventListener('change', onMediaChange)
})
onBeforeUnmount(() => media.removeEventListener('change', onMediaChange))
</script>

<template>
  <div class="columns">
    <section class="card main" aria-label="營運摘要">
      <div v-if="compact" class="main-head">
        <button
          type="button"
          class="history-open"
          :aria-expanded="historyOpen"
          @click="historyOpen = true"
        >
          <AppIcon name="history" :size="17" />摘要紀錄
        </button>
      </div>

      <p v-if="generateError" class="generate-error" role="alert">{{ generateError }}</p>
      <div class="content">
        <!-- 新增摘要畫面：期間跟著儀表板上方的本期變，按下去就用這段期間產生 -->
        <div v-if="!selectedId && canGenerate" class="new-summary">
          <!-- 本期和按鈕同一行：按下去用的就是旁邊這段期間 -->
          <div class="new-row">
            <p v-if="period" class="new-period">
              <AppIcon name="cal" :size="16" />
              <span
                >本期：<span class="mono">{{ period[0] }} ～ {{ period[1] }}</span></span
              >
            </p>
            <el-button
              type="primary"
              :loading="isSubmitting"
              :disabled="hasGenerating"
              :title="hasGenerating ? '已有一份摘要正在產生，完成後即可再次產生' : undefined"
              @click="generate"
            >
              產生摘要
            </el-button>
          </div>
          <p class="new-hint">
            點選「產生摘要」依所選期間建立<template v-if="list.length"
              >，或從{{ compact ? '「摘要紀錄」' : '右側紀錄' }}查看既有摘要</template
            >。
          </p>
        </div>
        <template v-else-if="!selectedId">
          <p v-if="isListLoading" class="state loading-hint" role="status">載入中…</p>
          <div v-else-if="listError" class="state error" role="alert">
            <p>{{ listError }}</p>
            <button type="button" class="btn" @click="loadList(0)">重新載入</button>
          </div>
          <p v-else-if="!list.length" class="state empty">尚未產生營運摘要。</p>
          <p v-else class="state empty">
            請從{{ compact ? '「摘要紀錄」' : '右側紀錄' }}查看既有摘要。
          </p>
        </template>
        <div v-else-if="detail.error.value" class="state error" role="alert">
          <p>{{ detail.error.value }}</p>
          <button type="button" class="btn" @click="detail.load(selectedId)">重新載入</button>
        </div>
        <p
          v-else-if="detail.isLoading.value || !detail.summary.value"
          class="state loading-hint"
          role="status"
        >
          載入中…
        </p>
        <OperationalSummaryContent v-else :summary="detail.summary.value" />
      </div>
    </section>

    <OperationalSummaryHistory
      v-if="!compact"
      class="card"
      :summaries="list"
      :total="total"
      :active-id="selectedId"
      :is-loading="isListLoading"
      :error="listError"
      :has-more="page + 1 < totalPages"
      :creatable="canGenerate"
      @select="select"
      @new="startNew"
      @more="loadList(page + 1)"
      @reload="loadList(0)"
    />
  </div>

  <el-drawer
    v-if="compact"
    v-model="historyOpen"
    class="summary-history-drawer"
    direction="rtl"
    size="min(320px, 92vw)"
    :with-header="false"
    append-to-body
  >
    <OperationalSummaryHistory
      :summaries="list"
      :total="total"
      :active-id="selectedId"
      :is-loading="isListLoading"
      :error="listError"
      :has-more="page + 1 < totalPages"
      closable
      :creatable="canGenerate"
      @select="select"
      @new="startNew"
      @more="loadList(page + 1)"
      @reload="loadList(0)"
      @close="historyOpen = false"
    />
  </el-drawer>
</template>

<style scoped>
/* 撐滿儀表板剩下的高度：內容和紀錄各自在框裡捲動 */
.columns {
  display: grid;
  flex: 1;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: var(--gap);
  min-height: 0;
  font-variant-numeric: tabular-nums;
  color: var(--ink);
}

.main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}

.main-head {
  display: flex;
  flex: none;
  justify-content: flex-end;
  padding: 10px 16px;
  border-bottom: 1px solid var(--line);
}

.history-open {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: #fff;
  font-size: 13px;
  color: var(--accent-strong);
}

.history-open:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.history-open:focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: 2px;
}

.generate-error {
  flex: none;
  padding: 8px 22px;
  background: var(--danger-soft);
  font-size: 13px;
  color: var(--danger);
}

.content {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  padding: 20px 28px 28px;
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}

.content:hover {
  scrollbar-color: var(--line) transparent;
}

/* 摘要內容撐滿框的高度，產生中的轉圈才能在框的正中間；文字段落的寬度由摘要內容元件自己限制 */
.content > :deep(.summary-content) {
  flex: 1 0 auto;
}

.state {
  font-size: 15px;
  line-height: 1.7;
  color: var(--ink-3);
}

/* 新增摘要畫面：整塊在框的正中間，裡面兩行的字首對齊 */
.new-summary {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
  margin: auto;
}

.new-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 16px;
}

.new-period {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  color: var(--ink-2);
}

/* 月曆圖示：主色，同儀表板「狀態基準日」前面的時鐘 */
.new-period > .icon {
  flex: none;
  color: var(--accent);
}

.new-period .mono {
  font-size: 15px;
  color: var(--ink);
}

.new-hint {
  font-size: 14px;
  color: var(--ink-3);
}

/* 還沒選摘要時的提示：在框的正中間 */
.state.empty {
  margin: auto;
  text-align: center;
}

.state.error p {
  margin-bottom: 8px;
  color: var(--danger);
}

@media (max-width: 1100px) {
  .columns {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 900px) {
  .main {
    min-height: max(520px, 78vh);
  }

  .content {
    padding-inline: 16px;
  }
}
</style>
