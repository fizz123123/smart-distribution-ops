<script setup>
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { SUMMARY_STATUS } from '@/config/analytics'
import { formatDateTime } from '@/utils/format'

// 營運摘要頁右側的摘要紀錄：後端依產生時間新到舊、每頁 20 筆。
// 只列自己產生的；有 AI_SUMMARY_VIEW_ALL 時列全部。每筆顯示產生時間、狀態、摘要期間與總結第一句。
defineProps({
  summaries: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  activeId: { type: Number, default: null },
  isLoading: { type: Boolean, default: false },
  error: { type: String, default: '' },
  hasMore: { type: Boolean, default: false },
  closable: { type: Boolean, default: false }, // 窄螢幕放在側邊面板時顯示關閉鈕
  creatable: { type: Boolean, default: false }, // 有產生權限時顯示「新增摘要」（同營運助理的「新增對話」）
})
const emit = defineEmits(['select', 'new', 'more', 'reload', 'close'])
</script>

<template>
  <aside class="history" aria-labelledby="summary-history-title">
    <div class="history-head">
      <AppIcon name="history" />
      <h2 id="summary-history-title">摘要紀錄</h2>
      <span class="count mono">{{ total }}</span>
      <button
        v-if="closable"
        type="button"
        class="icon-btn close"
        aria-label="關閉摘要紀錄"
        @click="emit('close')"
      >
        <AppIcon name="close" />
      </button>
    </div>
    <button v-if="creatable" type="button" class="new-summary" @click="emit('new')">
      <AppIcon name="plus" :size="17" />新增摘要
    </button>

    <div class="history-list">
      <p v-if="isLoading" class="state loading-hint" role="status">載入中…</p>
      <div v-else-if="error" class="state error" role="alert">
        <p>{{ error }}</p>
        <button type="button" class="btn" @click="emit('reload')">重新載入</button>
      </div>
      <p v-else-if="!summaries.length" class="state">尚無營運摘要。</p>
      <template v-else>
        <button
          v-for="s in summaries"
          :key="s.id"
          type="button"
          class="item"
          :aria-current="s.id === activeId ? 'true' : undefined"
          @click="emit('select', s.id)"
        >
          <!-- 期間自己一行，不會被狀態標籤擠到換行；狀態放在最下面一行的右邊 -->
          <span class="item-top mono">{{ s.from }}～{{ s.to }}</span>
          <span v-if="s.headline" class="item-headline">{{ s.headline }}</span>
          <span class="item-foot">
            <span class="item-by">
              {{ s.requestedBy?.name }}・<span class="mono">{{
                formatDateTime(s.requestedAt)
              }}</span>
            </span>
            <StatusTag v-bind="SUMMARY_STATUS[s.status]" />
          </span>
        </button>
        <button v-if="hasMore" type="button" class="more" @click="emit('more')">載入更多</button>
      </template>
    </div>
  </aside>
</template>

<style scoped>
.history {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  padding: 16px 14px 12px;
}

.history-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  color: var(--accent);
}

.history-head h2 {
  font-size: 17.5px;
  font-weight: 600;
  color: var(--ink);
}

.count {
  min-width: 20px;
  padding: 0 5px;
  border-radius: 4px;
  background: var(--accent-soft);
  font-size: 13px;
  font-weight: 700;
  text-align: center;
  color: var(--accent-strong);
}

.close {
  margin-left: auto;
}

/* 新增摘要：樣式同營運助理的「新增對話」 */
.new-summary {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 38px;
  margin-bottom: 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: #fff;
  font-size: 16px;
  font-weight: 600;
  color: var(--accent-strong);
}

.new-summary:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.history-list {
  flex: 1;
  min-height: 0;
  margin: 0 -6px;
  padding: 0 6px;
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}

.history-list:hover {
  scrollbar-color: var(--line) transparent;
}

.item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  padding: 10px;
  border: 0;
  border-radius: var(--r-sm);
  background: none;
  text-align: left;
  color: var(--ink);
}

.item + .item {
  margin-top: 2px;
}

.item:hover {
  background: var(--subtle);
}

.item[aria-current='true'] {
  background: var(--accent-soft);
}

.item-top {
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
  color: var(--accent-strong);
}

.item-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.item-headline {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow-wrap: anywhere;
  font-size: 15px;
  line-height: 1.6;
  color: var(--ink-2);
}

.item-by {
  min-width: 0;
  font-size: 12.5px; /* 比其他小字小一點，人名、日期與時間才放得進同一行 */
  color: var(--ink-3);
}

.state {
  padding: 8px;
  font-size: 15.5px;
  line-height: 1.7;
  color: var(--ink-3);
}

.state.error p {
  margin-bottom: 8px;
  color: var(--danger);
}

.more {
  width: 100%;
  margin-top: 6px;
  padding: 8px;
  border: 0;
  background: none;
  font-size: 15px;
  color: var(--accent);
}

.more:hover {
  text-decoration: underline;
}

.icon-btn {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: 0;
  border-radius: var(--r-xs);
  background: none;
  color: var(--ink-2);
}

.icon-btn:hover {
  background: var(--accent-soft);
}

:is(.item, .more, .icon-btn, .new-summary):focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}
</style>
