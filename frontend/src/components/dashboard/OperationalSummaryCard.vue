<script setup>
import { onMounted, ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'

import { fetchOperationalSummaries } from '@/api/operationalSummaries'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { SUMMARY_STATUS } from '@/config/analytics'
import { useOperationalSummary } from '@/composables/useOperationalSummary'
import { formatDateTime } from '@/utils/format'

// 營運總覽左邊的營運摘要精簡卡：最新一份的狀態與總結第一句。
// 產生中每 3 秒查一次，完成後換成新的第一句。產生摘要、完整內容與歷史紀錄在「營運摘要」分頁。

const latest = shallowRef(null) // 清單的第一筆（OperationalSummaryListItemResponse）
const isLoading = ref(true)
const loadError = ref('')

const polling = useOperationalSummary({ onSettled: loadLatest })

async function loadLatest() {
  loadError.value = ''
  try {
    const page = await fetchOperationalSummaries({ page: 0, size: 1 })
    latest.value = page.content[0] ?? null
    if (latest.value?.status === 'GENERATING') polling.load(latest.value.id, { quiet: true })
  } catch (e) {
    loadError.value = e.message
  } finally {
    isLoading.value = false
  }
}

onMounted(loadLatest)
</script>

<template>
  <section class="card summary-card" aria-labelledby="summary-heading">
    <div class="ana-section-heading">
      <h2 id="summary-heading">營運摘要</h2>
    </div>

    <div class="body">
      <div v-if="isLoading" class="ana-state" role="status">載入中…</div>
      <div v-else-if="loadError" class="ana-state ana-error" role="alert">
        <p>{{ loadError }}</p>
        <button type="button" class="btn" @click="loadLatest">重新載入</button>
      </div>
      <p v-else-if="!latest" class="empty">還沒有營運摘要，可以到「營運摘要」分頁產生。</p>

      <template v-else>
        <p class="meta">
          <StatusTag v-bind="SUMMARY_STATUS[latest.status]" />
          <span>
            期間 <span class="mono">{{ latest.from }}～{{ latest.to }}</span>
          </span>
          <span>
            {{ latest.requestedBy?.name }} 產生於
            <span class="mono">{{ formatDateTime(latest.requestedAt) }}</span>
          </span>
        </p>
        <p v-if="latest.status === 'GENERATING'" class="headline muted" role="status">
          <AppIcon name="refresh" class="spin" />摘要產生中，完成後會顯示在這裡。
        </p>
        <p v-else-if="latest.status === 'FAILED'" class="headline failed">
          這次沒有產生成功，可以到「營運摘要」分頁重新產生。
        </p>
        <p v-else class="headline">{{ latest.headline }}</p>
        <RouterLink
          class="ana-text-btn more"
          :to="{ name: 'dashboard', query: { tab: 'summary', id: latest.id } }"
        >
          查看完整摘要<AppIcon name="chevronRight" :size="15" />
        </RouterLink>
      </template>
    </div>
  </section>
</template>

<style scoped>
.summary-card {
  align-self: start;
  padding: 16px 18px;
}

.body {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--line-soft);
}

.empty {
  font-size: 13px;
  color: var(--ink-3);
}

.meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 16px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.headline {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  padding: 12px 14px;
  border-radius: var(--r-md);
  background: var(--subtle);
  font-size: 14px;
  line-height: 1.7;
  color: var(--ink);
}

.headline.muted {
  color: var(--ink-3);
}

.headline.failed {
  background: var(--danger-soft);
  color: var(--danger);
}

.more {
  margin-top: 8px;
  text-decoration: none;
}

.spin {
  flex: none;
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
</style>
