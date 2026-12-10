<script setup>
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
// 產生中、失敗的提示用儀表板共用的 ana-state 樣式；營運摘要頁直接打開時也要載入
import '@/components/dashboard/analytics.css'
import {
  OWNER_ROLE_LABELS,
  SEVERITY_LABELS,
  SUMMARY_GROUPS,
  SUMMARY_SOURCE_LINKS,
  SUMMARY_STATUS,
  summaryCoverageText,
} from '@/config/analytics'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

// 一份營運摘要的完整內容（OperationalSummaryResponse）：期間與產生者，
// 產生中顯示等待提示，失敗顯示後端的原因，完成時依序列出總結、四組分析與資料限制。
// 失敗的摘要只留紀錄，要再試由營運摘要頁上方的「產生摘要」再產生一份。
// 模型名稱、提示詞版本與送出的輸入快照是技術資料，不顯示。
const props = defineProps({
  summary: { type: Object, required: true },
})

const authStore = useAuthStore()

// 這份摘要涵蓋哪些分析（後端依產生者的權限決定）
const coverage = computed(() => summaryCoverageText(props.summary.sections))

const sourceMap = computed(
  () => new Map((props.summary.sourceReferences ?? []).map((s) => [s.refId, s])),
)
// 沒有內容的一組不顯示
const groups = computed(() =>
  SUMMARY_GROUPS.map((g) => ({ ...g, items: props.summary[g.key] ?? [] })).filter(
    (g) => g.items.length,
  ),
)
const sourcesOf = (item) =>
  (item.sourceReferenceIds ?? []).map((refId) => sourceMap.value.get(refId)).filter(Boolean)
// 來源連到站內詳情頁；沒有查看權限的只顯示文字
const linkOf = (source) => {
  const link = SUMMARY_SOURCE_LINKS[source.type]
  return link && authStore.hasPermission(link.permission)
    ? { name: link.route, params: { id: source.id } }
    : null
}
const sourceText = (source) => [source.code, source.name].filter(Boolean).join(' ')
</script>

<template>
  <div class="summary-content">
    <!-- 摘要期間放在最上面當標題：每份摘要各有自己的期間，不會跟著頁面上選的本期改變 -->
    <h2 class="period-title">
      摘要期間 <span class="mono">{{ summary.from }}～{{ summary.to }}</span>
    </h2>
    <p class="meta">
      <StatusTag v-bind="SUMMARY_STATUS[summary.status]" />
      <span v-if="summary.previousFrom">
        對照 <span class="mono">{{ summary.previousFrom }}～{{ summary.previousTo }}</span>
      </span>
      <span>
        {{ summary.requestedBy?.name }} 產生於
        <span class="mono">{{ formatDateTime(summary.requestedAt) }}</span>
      </span>
      <span v-if="coverage">涵蓋：{{ coverage }}</span>
    </p>

    <div v-if="summary.status === 'GENERATING'" class="ana-state generating" role="status">
      <AppIcon name="refresh" :size="28" class="spin" />
      <p>摘要產生中，約需 30～60 秒，完成後將顯示於此。</p>
    </div>

    <div v-else-if="summary.status === 'FAILED'" class="ana-state ana-error" role="alert">
      <p>{{ summary.errorMessage }}</p>
    </div>

    <template v-else>
      <section class="executive" aria-labelledby="summary-executive-title">
        <h3 id="summary-executive-title">總結</h3>
        <p>{{ summary.executiveSummary }}</p>
      </section>

      <section v-for="group in groups" :key="group.key" class="group">
        <h3>{{ group.label }}</h3>
        <article v-for="(item, i) in group.items" :key="i" class="finding">
          <div class="finding-head">
            <StatusTag v-bind="SEVERITY_LABELS[item.severity]" />
            <strong>{{ item.title }}</strong>
            <span v-if="item.ownerRole" class="owner">
              負責：{{ OWNER_ROLE_LABELS[item.ownerRole] ?? item.ownerRole }}
            </span>
          </div>
          <p class="description">{{ item.description }}</p>
          <p v-if="item.evidence" class="evidence">依據：{{ item.evidence }}</p>
          <div v-if="sourcesOf(item).length" class="sources">
            <template v-for="source in sourcesOf(item)" :key="source.refId">
              <RouterLink v-if="linkOf(source)" class="source" :to="linkOf(source)">
                {{ sourceText(source) }}
              </RouterLink>
              <span v-else class="source plain">{{ sourceText(source) }}</span>
            </template>
          </div>
        </article>
      </section>

      <section v-if="summary.dataLimitations?.length" class="group">
        <h3>資料限制</h3>
        <ul class="limitations">
          <li v-for="(text, i) in summary.dataLimitations" :key="i">{{ text }}</li>
        </ul>
      </section>
    </template>
  </div>
</template>

<style scoped>
/* 撐滿外層的高度：產生中時轉圈放在剩下空間的正中間 */
.summary-content {
  display: flex;
  flex-direction: column;
}

/* 文字段落最寬 880px，太寬不好讀；產生中的區塊不限寬，才會在框的正中間 */
.summary-content > :not(.generating) {
  max-width: 880px;
}

.period-title {
  margin-bottom: 6px;
  font-size: 18px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--accent-strong);
}

.meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 16px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.spin {
  animation: spin 1.2s linear infinite;
}

/* 產生中：圖示與文字在框內上下左右置中 */
.generating {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
  font-size: 15px;
}

.generating .spin {
  color: var(--accent);
}

.generating p {
  margin: 0;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .spin {
    animation: none;
  }
}

/* 總結：整份摘要最重要的一段，淡藍底加左側藍線，和下面各組內容分開 */
.executive {
  margin-top: 12px;
  padding: 12px 16px 14px;
  border-left: 3px solid var(--accent);
  border-radius: 0 var(--r-md) var(--r-md) 0;
  background: var(--accent-soft);
}

.executive h3 {
  margin-bottom: 4px;
  font-size: 15px;
  font-weight: 700;
  color: var(--accent-strong);
}

.executive p {
  font-size: 15px;
  line-height: 1.8;
  color: var(--ink);
}

.group {
  margin-top: 18px;
}

.group > h3 {
  margin-bottom: 4px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.finding {
  padding: 10px 0;
  border-bottom: 1px solid var(--line-soft);
}

.finding:last-child {
  border-bottom: 0;
}

.finding-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 10px;
  font-size: 14px;
  color: var(--ink);
}

.owner {
  font-size: 12px;
  color: var(--ink-3);
}

.description {
  margin-top: 4px;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--ink-2);
}

.evidence {
  margin-top: 4px;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--ink-3);
}

.sources {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.source {
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--accent-soft);
  font-size: 12px;
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.source:hover {
  text-decoration: underline;
}

.source.plain {
  background: var(--subtle);
  color: var(--ink-3);
}

.limitations {
  margin: 0;
  padding-left: 18px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--ink-3);
}
</style>
