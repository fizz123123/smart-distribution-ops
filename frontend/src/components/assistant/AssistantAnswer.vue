<script setup>
import { ElMessage } from 'element-plus'
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import {
  SOURCE_TYPE_LABELS,
  analysisReferences,
  answerBlocks,
  sourceLink,
} from '@/config/assistant'
import { useAuthStore } from '@/stores/auth'

// 營運助理的一則回答（TurnResponse）：結論與重點、參考資料、建議追問、複製回答。
// 失敗的一輪沒有回答，顯示後端的原因，可以用同一個問題重新提問。
const props = defineProps({
  turn: { type: Object, required: true },
  sources: { type: Map, required: true }, // 這段對話引用過的來源，用來把查詢條件換成名稱
  disabled: { type: Boolean, default: false }, // 回覆中不能再送出問題
})
const emit = defineEmits(['ask'])

const authStore = useAuthStore()
const hasPermission = (p) => authStore.hasPermission(p)

const blocks = computed(() => answerBlocks(props.turn.answer))
const analyses = computed(() =>
  analysisReferences(props.turn.toolCalls, props.sources, hasPermission),
)
const related = computed(() =>
  (props.turn.sourceReferences ?? []).map((s) => ({
    ...s,
    kind: SOURCE_TYPE_LABELS[s.type] ?? '',
    to: sourceLink(s, hasPermission),
  })),
)
const referenceCount = computed(() => analyses.value.length + related.value.length)

async function copyAnswer() {
  try {
    await navigator.clipboard.writeText(props.turn.answer)
    ElMessage.success('已複製回答')
  } catch {
    ElMessage.info('無法存取剪貼簿，請選取回答文字後複製。')
  }
}
</script>

<template>
  <div class="answer">
    <template v-if="turn.status === 'FAILED'">
      <p class="failed" role="alert">{{ turn.errorMessage || '本次查詢未完成。' }}</p>
      <div class="followups">
        <button type="button" :disabled="disabled" @click="emit('ask', turn.question)">
          重新提問
        </button>
      </div>
    </template>

    <template v-else>
      <template v-for="(block, i) in blocks" :key="i">
        <p v-if="block.type === 'text'" class="text">{{ block.text }}</p>
        <ul v-else class="points">
          <li v-for="(item, j) in block.items" :key="j">
            <strong v-if="item.label">{{ item.label }}</strong
            >{{ item.text }}
          </li>
        </ul>
      </template>

      <section v-if="referenceCount" class="references" aria-label="參考資料">
        <h4>
          <AppIcon name="doc" :size="15" />參考資料<span class="count mono">{{
            referenceCount
          }}</span>
        </h4>
        <div class="ref-box">
          <template v-if="analyses.length">
            <p class="ref-group">分析</p>
            <component
              :is="a.to ? RouterLink : 'div'"
              v-for="a in analyses"
              :key="`${a.label}|${a.note}`"
              :to="a.to ?? undefined"
              class="ref"
              :class="{ plain: !a.to }"
            >
              <AppIcon name="chart" :size="16" />
              <span class="ref-text">
                <strong>{{ a.label }}</strong>
                <small v-if="a.note" class="mono">{{ a.note }}</small>
              </span>
              <AppIcon v-if="a.to" class="arrow" name="chevronRight" :size="14" />
            </component>
          </template>
          <template v-if="related.length">
            <p class="ref-group">相關資料</p>
            <component
              :is="s.to ? RouterLink : 'div'"
              v-for="s in related"
              :key="s.refId"
              :to="s.to ?? undefined"
              class="ref"
              :class="{ plain: !s.to }"
            >
              <AppIcon name="doc" :size="16" />
              <span class="ref-text">
                <strong class="mono">{{ s.code || s.name }}</strong>
                <small>{{ [s.kind, s.code ? s.name : ''].filter(Boolean).join('・') }}</small>
              </span>
              <AppIcon v-if="s.to" class="arrow" name="chevronRight" :size="14" />
            </component>
          </template>
        </div>
      </section>

      <section v-if="turn.followUpQuestions?.length" class="extend" aria-label="延伸查詢">
        <h4><AppIcon name="search" :size="15" />延伸查詢</h4>
        <div class="followups">
          <button
            v-for="q in turn.followUpQuestions"
            :key="q"
            type="button"
            :disabled="disabled"
            @click="emit('ask', q)"
          >
            {{ q }}
          </button>
        </div>
      </section>

      <div class="tools">
        <button
          type="button"
          class="icon-btn"
          aria-label="複製回答"
          title="複製回答"
          @click="copyAnswer"
        >
          <AppIcon name="copy" :size="15" />
        </button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.answer {
  font-size: 16.5px;
  line-height: 1.8;
  color: var(--ink);
}

.text + .text,
.points + .text {
  margin-top: 10px;
}

.points {
  margin: 10px 0 0;
  padding-left: 20px;
}

.points li + li {
  margin-top: 7px;
}

/* 圓點用孔雀藍、標籤用深藍，和內文的深墨色分開 */
.points li::marker {
  color: var(--accent);
}

.points strong {
  font-weight: 600;
  color: var(--accent-strong);
}

.failed {
  color: var(--danger);
}

/* 「參考資料」「延伸查詢」的小標 */
:is(.references, .extend) h4 {
  display: flex;
  align-items: center;
  gap: 7px;
  margin: 22px 0 8px;
  font-size: 15.5px;
  font-weight: 700;
  color: var(--ink);
}

.count {
  min-width: 20px;
  padding: 0 5px;
  border-radius: 4px;
  background: var(--accent-soft);
  font-size: 12px;
  text-align: center;
  color: var(--accent-strong);
}

.ref-box {
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
}

.ref-group {
  padding: 6px 12px;
  border-bottom: 1px solid var(--line-soft);
  background: var(--subtle);
  font-size: 14px;
  line-height: 1.5;
  color: var(--ink-2);
}

.ref + .ref-group {
  border-top: 1px solid var(--line-soft);
}

.ref {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  line-height: 1.5;
  color: var(--ink);
  text-decoration: none;
}

.ref + .ref {
  border-top: 1px solid var(--line-soft);
}

a.ref:hover {
  background: var(--subtle);
}

.ref > .icon {
  color: var(--accent);
}

.ref-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.ref-text strong {
  font-size: 15.5px;
  font-weight: 600;
  color: var(--accent-strong);
}

.ref.plain .ref-text strong {
  color: var(--ink-2);
}

.ref-text small {
  overflow-wrap: anywhere;
  font-size: 14px;
  color: var(--ink-2);
}

.arrow {
  margin-left: auto;
  color: var(--ink-3);
}

.followups {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 14px;
}

.extend .followups {
  margin-top: 0;
}

.followups button {
  padding: 6px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-xs);
  background: #fff;
  font-size: 15.5px;
  line-height: 1.5;
  text-align: left;
  color: var(--accent);
  font-weight: 500;
}

.followups button:hover:not(:disabled) {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.followups button:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.tools {
  display: flex;
  margin-top: 8px;
}

.icon-btn {
  display: grid;
  place-items: center;
  width: 29px;
  height: 29px;
  border: 0;
  border-radius: var(--r-xs);
  background: none;
  color: var(--ink-3);
}

.icon-btn:hover {
  background: var(--accent-soft);
  color: var(--accent-strong);
}

:is(.ref, .followups button, .icon-btn):focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: -2px;
}
</style>
