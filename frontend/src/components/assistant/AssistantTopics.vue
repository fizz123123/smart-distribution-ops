<script setup>
import AppIcon from '@/components/AppIcon.vue'

// 查詢主題：點了直接以主題名稱提問，之後的追問由回答附的建議追問接續。
// 主題由頁面依權限篩好傳進來（config/assistant.js 的 availableAssistantTopics）
defineProps({
  topics: { type: Array, required: true },
  disabled: { type: Boolean, default: false }, // 回覆中不能再送出問題
})
const emit = defineEmits(['ask'])
</script>

<template>
  <div class="topics">
    <p class="prompt">查詢主題</p>
    <div class="topic-grid">
      <button
        v-for="t in topics"
        :key="t.id"
        type="button"
        class="topic"
        :disabled="disabled"
        @click="emit('ask', t.title)"
      >
        <span class="topic-icon" :class="t.tone"><AppIcon :name="t.icon" :size="20" /></span>
        <span class="topic-text">
          <strong>{{ t.title }}</strong>
          <small>{{ t.desc }}</small>
        </span>
        <AppIcon class="arrow" name="chevronRight" :size="15" />
      </button>
    </div>
  </div>
</template>

<style scoped>
.prompt {
  margin-bottom: 12px;
  font-size: 17px;
  font-weight: 700;
  color: var(--accent-strong);
}

.topic-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.topic {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 13px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: #fff;
  text-align: left;
  color: var(--ink);
  transition:
    background 0.15s,
    border-color 0.15s;
}

.topic:hover:not(:disabled) {
  border-color: var(--accent);
  background: var(--subtle);
}

.topic-icon {
  display: grid;
  flex: none;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: var(--r-sm);
  background: var(--accent-soft);
  color: var(--accent);
}

/* 主題圖示的顏色：每個主題一種，紅色留給逾期不用 */
.topic-icon.brown {
  background: #efe3d7;
  color: #7a4a24;
}

.topic-icon.green {
  background: #d6ebcc;
  color: #05613a;
}

.topic-icon.orange {
  background: #fde3bf;
  color: #a3410a;
}

.topic-icon.purple {
  background: #e6defa;
  color: #5b3fa8;
}

.topic-icon.pink {
  background: #fadbe8;
  color: #a8306a;
}

.topic-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.topic-text strong {
  font-size: 16.5px;
  font-weight: 600;
}

.topic-text small {
  font-size: 14px;
  line-height: 1.5;
  color: var(--ink-2);
}

.arrow {
  margin-left: auto;
  color: var(--ink-3);
}

button:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.topic:focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}

@media (prefers-reduced-motion: reduce) {
  .topic {
    transition: none;
  }
}

@media (max-width: 600px) {
  .topic-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
