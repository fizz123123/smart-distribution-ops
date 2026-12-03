<script setup>
import { computed, ref, watch } from 'vue'

import { fetchApprovalHistory } from '@/api/approvals'
import AppIcon from '@/components/AppIcon.vue'
import { useAsync } from '@/composables/useAsync'
import { actionLabel, roundResult } from '@/config/approvals'
import { formatDateTime } from '@/utils/format'

// 詳情頁的「核准紀錄」（GET /approval-requests/history）：看得到這筆資料的人都能看，建立者也看得到退回原因。
// 左邊時間軸：每次送審是一輪，最新的在上面，最下面是建立；點一輪展開它的送審、核准、退回。
// 右邊：展開那一輪的意見。送審不能寫意見（後端固定留空），所以只會有主管的核准或退回意見。
// 後端的稽核紀錄沒有查詢 API（D-060），所以時間軸沒有每次編輯，只有建立和送審輪次。
// 父元件送審後呼叫 reload() 更新。
const props = defineProps({
  targetType: { type: String, required: true }, // 後端 ApprovalTargetType，例如 CUSTOMER
  targetId: { type: Number, required: true },
  createdAt: { type: String, default: '' }, // 資料本身的建立時間，放在時間軸最下面
})

const { data, isLoading, error, reload } = useAsync(() =>
  fetchApprovalHistory(props.targetType, props.targetId),
)

// 後端依時間由舊到新排好；同一個核准申請是同一輪，整理成「一輪一組」後把最新的放上面
const rounds = computed(() => {
  const groups = new Map()
  for (const entry of data.value?.entries ?? []) {
    if (!groups.has(entry.approvalRequestId)) {
      groups.set(entry.approvalRequestId, {
        id: entry.approvalRequestId,
        roundNo: entry.roundNo,
        entries: [],
      })
    }
    groups.get(entry.approvalRequestId).entries.push(entry)
  }
  return [...groups.values()].reverse().map((round) => ({
    ...round,
    submittedAt: round.entries[0].createdAt,
    result: roundResult(round.entries.at(-1).actionType, props.targetType),
    comments: round.entries.filter((e) => e.comment),
  }))
})

// 一次展開一輪，右邊顯示它的意見；資料載入或更新後預設展開最新一輪
const openId = ref(null)
const openRound = computed(() => rounds.value.find((r) => r.id === openId.value) ?? null)

watch(rounds, (list) => (openId.value = list[0]?.id ?? null), { immediate: true })

const toggle = (id) => (openId.value = openId.value === id ? null : id)

defineExpose({ reload })
</script>

<template>
  <section class="card" aria-labelledby="approval-history-title">
    <div class="card-head">
      <h3 id="approval-history-title"><AppIcon name="clock" />核准紀錄</h3>
    </div>

    <p v-if="error" class="state error" role="alert">
      {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
    </p>
    <p v-else-if="isLoading && !data" class="state">載入中…</p>

    <div v-else class="body">
      <ol class="timeline" aria-label="核准進度，最新的在上面">
        <li
          v-for="round in rounds"
          :key="round.id"
          class="node"
          :class="[round.result.tone, { open: round.id === openId }]"
        >
          <span class="dot" aria-hidden="true"></span>
          <button
            type="button"
            class="node-head"
            :aria-expanded="round.id === openId"
            :aria-controls="`approval-round-${round.id}`"
            @click="toggle(round.id)"
          >
            <span class="node-title">
              第 {{ round.roundNo }} 輪
              <span class="result">{{ round.result.text }}</span>
            </span>
            <span class="time mono">送審 {{ formatDateTime(round.submittedAt) }}</span>
            <AppIcon name="chevron" :size="16" class="chev" />
          </button>
          <ol v-if="round.id === openId" :id="`approval-round-${round.id}`" class="steps">
            <li v-for="(e, i) in round.entries" :key="i" :class="`step-${e.actionType}`">
              <b>{{ actionLabel(e.actionType, targetType) }}</b>
              <span>{{ e.actor?.name ?? '—' }}</span>
              <span class="mono">{{ formatDateTime(e.createdAt) }}</span>
            </li>
          </ol>
        </li>
        <li v-if="createdAt" class="node created">
          <span class="dot" aria-hidden="true"></span>
          <div class="node-head static">
            <span class="node-title">建立</span>
            <span class="time mono">{{ formatDateTime(createdAt) }}</span>
          </div>
        </li>
      </ol>

      <div class="comments" aria-live="polite">
        <h4 class="comments-title">
          {{ openRound ? `第 ${openRound.roundNo} 輪的意見` : '意見' }}
        </h4>
        <p v-if="!rounds.length" class="empty">還沒有送審紀錄</p>
        <p v-else-if="!openRound" class="empty">點左邊的一輪查看意見</p>
        <p v-else-if="!openRound.comments.length" class="empty">這一輪沒有意見</p>
        <ul v-else class="comment-list">
          <li v-for="(c, i) in openRound.comments" :key="i">
            <div class="who">
              <b :class="`step-${c.actionType}`">{{ actionLabel(c.actionType, targetType) }}</b>
              <span>{{ c.actor?.name ?? '—' }}</span>
              <span class="mono">{{ formatDateTime(c.createdAt) }}</span>
            </div>
            <p class="comment" :class="`step-${c.actionType}`">{{ c.comment }}</p>
          </li>
        </ul>
      </div>
    </div>
  </section>
</template>

<style scoped>
.state {
  padding: 32px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

/* 左邊時間軸、右邊意見並排；窄螢幕改上下排 */
.body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
}

.timeline {
  margin: 0;
  padding: 18px 24px 20px;
  list-style: none;
}

.comments {
  padding: 18px 24px 20px;
  border-left: 1px solid var(--line);
}

/* 每個節點左邊一顆點，點和點之間用直線連起來（最後一個不畫線） */
.node {
  position: relative;
  padding: 0 0 18px 28px;
}

.node:last-child {
  padding-bottom: 0;
}

.node::before {
  content: '';
  position: absolute;
  top: 16px;
  bottom: -2px;
  left: 6px;
  width: 2px;
  background: var(--line);
}

.node:last-child::before {
  display: none;
}

.dot {
  position: absolute;
  top: 5px;
  left: 0;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  background: var(--ink-muted);
  box-shadow: 0 0 0 3px var(--card);
}

.pending .dot {
  border: 2px solid var(--accent);
  background: var(--card);
}

.approved .dot {
  background: var(--success);
}

.returned .dot {
  background: var(--danger);
}

.node-head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 2px 8px;
  width: 100%;
  padding: 0;
  border: 0;
  background: none;
  text-align: left;
  font: inherit;
  color: inherit;
  cursor: pointer;
}

.node-head.static {
  cursor: default;
}

.node-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.result {
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
}

.approved .result {
  color: var(--success);
}

.returned .result {
  color: var(--danger);
}

.time {
  grid-column: 1;
  font-size: 12px;
  color: var(--ink-3);
}

.chev {
  grid-row: 1 / span 2;
  grid-column: 2;
  color: var(--ink-3);
  transition: transform 0.15s;
}

.open .chev {
  transform: rotate(180deg);
}

.node-head:hover .node-title {
  color: var(--accent);
}

.node-head.static:hover .node-title {
  color: var(--ink);
}

/* 展開後這一輪的每個動作 */
.steps {
  margin: 10px 0 0;
  padding: 10px 14px;
  border-radius: var(--r-md);
  background: var(--subtle);
  list-style: none;
}

.steps li,
.who {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--ink-2);
}

.steps b,
.who b {
  color: var(--ink);
}

b.step-APPROVE {
  color: var(--success);
}

b.step-RETURN {
  color: var(--danger);
}

.comments-title {
  margin-bottom: 12px;
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.empty {
  font-size: 13px;
  color: var(--ink-3);
}

.comment-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.comment-list li + li {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid var(--line-soft);
}

.comment {
  margin-top: 6px;
  padding: 10px 14px;
  border-radius: var(--r-md);
  background: var(--accent-soft);
  font-size: 14px;
  line-height: 1.6;
  color: var(--ink);
  white-space: pre-line;
  overflow-wrap: anywhere;
}

.comment.step-RETURN {
  background: var(--danger-soft);
}

.comment.step-APPROVE {
  background: var(--success-soft);
}

@media (max-width: 760px) {
  .body {
    grid-template-columns: minmax(0, 1fr);
  }

  .comments {
    border-top: 1px solid var(--line);
    border-left: 0;
  }
}
</style>
