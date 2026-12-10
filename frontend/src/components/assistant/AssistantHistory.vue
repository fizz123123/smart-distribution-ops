<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import { formatDate, formatTime, todayDate } from '@/utils/format'

// 營運助理右側的對話紀錄：後端只列自己的對話，依最後提問時間新到舊、每頁 20 筆。
// 依最後提問的日期分組；清單只有標題與時間，後端不提供搜尋。
const props = defineProps({
  conversations: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  activeId: { type: Number, default: null },
  isLoading: { type: Boolean, default: false },
  error: { type: String, default: '' },
  hasMore: { type: Boolean, default: false },
  closable: { type: Boolean, default: false }, // 窄螢幕放在側邊面板時顯示關閉鈕
})
const emit = defineEmits(['select', 'new', 'more', 'reload', 'close'])

const groups = computed(() => {
  const today = todayDate()
  const days = new Map()
  for (const c of props.conversations) {
    const date = formatDate(c.lastAskedAt)
    if (!days.has(date)) days.set(date, [])
    days.get(date).push(c)
  }
  return [...days.entries()].map(([date, items]) => ({
    date,
    title: date === today ? '今日' : date.replaceAll('-', '/'),
    items,
  }))
})
</script>

<template>
  <aside class="history" aria-labelledby="assistant-history-title">
    <div class="history-head">
      <AppIcon name="history" />
      <h2 id="assistant-history-title">對話紀錄</h2>
      <span class="count mono">{{ total }}</span>
      <button
        v-if="closable"
        type="button"
        class="icon-btn close"
        aria-label="關閉對話紀錄"
        @click="emit('close')"
      >
        <AppIcon name="close" />
      </button>
    </div>
    <button type="button" class="new-chat" @click="emit('new')">
      <AppIcon name="plus" :size="17" />新增對話
    </button>

    <div class="history-list">
      <p v-if="isLoading" class="state loading-hint" role="status">載入中…</p>
      <div v-else-if="error" class="state error" role="alert">
        <p>{{ error }}</p>
        <button type="button" class="btn" @click="emit('reload')">重新載入</button>
      </div>
      <p v-else-if="!conversations.length" class="state">尚無對話紀錄。</p>
      <template v-else>
        <template v-for="group in groups" :key="group.date">
          <p class="group-label">{{ group.title }}</p>
          <button
            v-for="c in group.items"
            :key="c.id"
            type="button"
            class="item"
            :aria-current="c.id === activeId ? 'true' : undefined"
            @click="emit('select', c.id)"
          >
            <strong>{{ c.title }}</strong>
            <time class="mono" :datetime="c.lastAskedAt">{{ formatTime(c.lastAskedAt) }}</time>
          </button>
        </template>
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
  margin-bottom: 14px;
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
  font-size: 12px;
  font-weight: 600;
  text-align: center;
  color: var(--accent-strong);
}

.close {
  margin-left: auto;
}

.new-chat {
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
  font-size: 15px;
  font-weight: 600;
  color: var(--accent-strong);
}

.new-chat:hover {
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

.group-label {
  margin: 10px 0 4px;
  padding: 0 8px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.group-label:first-child {
  margin-top: 0;
}

.item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  width: 100%;
  padding: 8px 10px;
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

.item strong {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow-wrap: anywhere;
  font-size: 14.5px;
  font-weight: 600;
  line-height: 1.55;
}

.item time {
  font-size: 12.5px;
  color: var(--ink-3);
}

.state {
  padding: 8px;
  font-size: 14.5px;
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
  font-size: 14px;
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

:is(.new-chat, .item, .more, .icon-btn):focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}
</style>
