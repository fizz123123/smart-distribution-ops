<script setup>
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import {
  OWNER_ROLE_LABELS,
  SEVERITY_LABELS,
  SUMMARY_GROUPS,
  SUMMARY_SOURCE_LINKS,
  SUMMARY_STATUS,
} from '@/config/analytics'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

// 一份營運摘要的完整內容（OperationalSummaryResponse）：期間與產生者，
// 產生中顯示等待提示，失敗顯示後端的原因，完成時依序列出總結、四組分析與資料限制。
// 模型名稱、提示詞版本與送出的輸入快照是技術資料，不顯示。
const props = defineProps({
  summary: { type: Object, required: true },
  canRegenerate: { type: Boolean, default: false },
  isSubmitting: { type: Boolean, default: false },
  regenerateDisabled: { type: Boolean, default: false },
})
const emit = defineEmits(['regenerate'])

const authStore = useAuthStore()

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
    <p class="meta">
      <StatusTag v-bind="SUMMARY_STATUS[summary.status]" />
      <span>
        期間 <span class="mono">{{ summary.from }}～{{ summary.to }}</span>
      </span>
      <span v-if="summary.previousFrom">
        對照 <span class="mono">{{ summary.previousFrom }}～{{ summary.previousTo }}</span>
      </span>
      <span>
        {{ summary.requestedBy?.name }} 產生於
        <span class="mono">{{ formatDateTime(summary.requestedAt) }}</span>
      </span>
    </p>

    <div v-if="summary.status === 'GENERATING'" class="ana-state" role="status">
      <AppIcon name="refresh" class="spin" />
      <p>摘要產生中，約需 30～60 秒。可以先去做別的事，完成後會顯示在這裡。</p>
    </div>

    <div v-else-if="summary.status === 'FAILED'" class="ana-state ana-error" role="alert">
      <p>{{ summary.errorMessage }}</p>
      <el-button
        v-if="canRegenerate"
        :loading="isSubmitting"
        :disabled="regenerateDisabled"
        @click="emit('regenerate')"
      >
        重新產生
      </el-button>
    </div>

    <template v-else>
      <p class="executive">{{ summary.executiveSummary }}</p>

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

.executive {
  margin-top: 12px;
  padding: 12px 14px;
  border-radius: var(--r-md);
  background: var(--subtle);
  font-size: 14px;
  line-height: 1.7;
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
