<script setup>
import { ChatLineSquare, CircleCheck } from '@element-plus/icons-vue'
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
//
// accordion：風琴式版面，放在分頁籤或面板裡用（外面已經有「核准紀錄」標題，所以不畫卡片和標題）。
// 一輪一列，點開才看到這一輪的送審、核准、退回與意見，一次只展開一輪。
const props = defineProps({
  targetType: { type: String, required: true }, // 後端 ApprovalTargetType，例如 CUSTOMER
  targetId: { type: Number, required: true },
  createdAt: { type: String, default: '' }, // 資料本身的建立時間，放在時間軸最下面
  accordion: { type: Boolean, default: false },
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

// 風琴式版面：時間軸圓點的顏色、意見區塊的標題
const TONE_COLORS = {
  approved: 'var(--success)',
  returned: 'var(--danger)',
  pending: 'var(--warning)',
}
const opinionTitle = (entry) =>
  entry.actionType === 'APPROVE'
    ? '核准意見'
    : entry.actionType === 'RETURN'
      ? `${actionLabel(entry.actionType, props.targetType)}原因`
      : '備註'

defineExpose({ reload })
</script>

<template>
  <div v-if="accordion" class="accordion" role="group" aria-label="核准紀錄">
    <p v-if="error" class="state error" role="alert">
      {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
    </p>
    <p v-else-if="isLoading && !data" class="state loading-hint">載入中…</p>
    <template v-else>
      <el-timeline>
        <el-timeline-item
          v-for="round in rounds"
          :key="round.id"
          :color="TONE_COLORS[round.result.tone]"
        >
          <el-collapse v-model="openId" accordion>
            <el-collapse-item :name="round.id">
              <template #title>
                <div class="round-title">
                  <strong>第 {{ round.roundNo }} 輪</strong>
                  <span class="round-result" :class="round.result.tone">{{
                    round.result.text
                  }}</span>
                  <small v-if="openId !== round.id" class="mono"
                    >送審 {{ formatDateTime(round.submittedAt) }}</small
                  >
                </div>
              </template>
              <div v-for="(e, i) in round.entries" :key="i" class="entry">
                <div class="entry-meta">
                  <b>{{ actionLabel(e.actionType, targetType) }}</b>
                  <span>{{ e.actor?.name ?? '—' }}</span>
                  <time class="mono">{{ formatDateTime(e.createdAt) }}</time>
                </div>
                <div v-if="e.comment" class="opinion" :class="`step-${e.actionType}`">
                  <el-icon :size="16">
                    <CircleCheck v-if="e.actionType === 'APPROVE'" />
                    <ChatLineSquare v-else />
                  </el-icon>
                  <div class="opinion-copy">
                    <strong>{{ opinionTitle(e) }}</strong>
                    <p>{{ e.comment }}</p>
                  </div>
                </div>
              </div>
              <p v-if="round.result.tone === 'pending'" class="pending-note">尚未審核</p>
            </el-collapse-item>
          </el-collapse>
        </el-timeline-item>
        <el-timeline-item v-if="createdAt" color="var(--ink-muted)">
          <div class="created-line">
            建立 <time class="mono">{{ formatDateTime(createdAt) }}</time>
          </div>
        </el-timeline-item>
      </el-timeline>
      <p v-if="!rounds.length" class="state">尚無送審紀錄</p>
    </template>
  </div>

  <section v-else class="card" aria-labelledby="approval-history-title">
    <div class="card-head">
      <h3 id="approval-history-title"><AppIcon name="clock" />核准紀錄</h3>
    </div>

    <p v-if="error" class="state error" role="alert">
      {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
    </p>
    <p v-else-if="isLoading && !data" class="state loading-hint">載入中…</p>

    <div v-else class="body">
      <ol class="timeline" aria-label="核准進度，由新到舊排列">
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
        <p v-if="!rounds.length" class="empty">尚無送審紀錄</p>
        <p v-else-if="!openRound" class="empty">請點選左側的送審輪次以查看審核意見</p>
        <p v-else-if="!openRound.comments.length" class="empty">此輪無審核意見</p>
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
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.result {
  font-size: 14px;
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
  font-size: 13px;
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
  font-size: 14px;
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
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.empty {
  font-size: 14px;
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
  font-size: 15px;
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

/* 風琴式版面（accordion）：細時間軸，一輪一列，點開看這一輪的經過與意見 */
.accordion {
  max-width: 900px;
  padding: 4px 10px 8px 2px;
}

.accordion :deep(.el-timeline) {
  margin: 0;
  padding-left: 0;
}

.accordion :deep(.el-timeline-item) {
  padding-bottom: 10px;
}

.accordion :deep(.el-timeline-item__wrapper) {
  top: 0;
  padding-left: 30px;
}

.accordion :deep(.el-timeline-item__tail) {
  top: 21px;
  left: 5px;
  border-left: 1px solid var(--line);
}

.accordion :deep(.el-timeline-item__node--normal) {
  top: 16px;
  left: 0;
  width: 11px;
  height: 11px;
}

.accordion :deep(.el-collapse),
.accordion :deep(.el-collapse-item__header),
.accordion :deep(.el-collapse-item__wrap) {
  border: 0;
  background: transparent;
}

.accordion :deep(.el-collapse-item__header) {
  gap: 12px;
  height: auto;
  min-height: 44px;
  padding: 6px 8px 6px 0;
  border-radius: var(--r-sm);
  font-weight: 400;
  line-height: 1.5;
}

.accordion :deep(.el-collapse-item__header:hover) {
  background: var(--subtle);
}

.accordion :deep(.el-collapse-item__content) {
  padding: 8px 0;
}

.round-title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  width: 100%;
  min-width: 0;
  font-size: 15px;
  text-align: left;
  color: var(--ink);
}

.round-title strong {
  font-weight: 700;
}

.round-result {
  padding: 2px 8px;
  border-radius: var(--r-xs);
  font-size: 13.5px;
  font-weight: 600;
  background: var(--warning-soft);
  color: var(--warning);
}

.round-result.approved {
  background: var(--success-soft);
  color: var(--success);
}

.round-result.returned {
  background: var(--danger-soft);
  color: var(--danger);
}

.round-title small {
  margin-left: auto;
  font-size: 13px;
  color: var(--ink-3);
}

.entry + .entry {
  margin-top: 12px;
}

.entry-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  font-size: 14.5px;
  color: var(--ink);
}

.entry-meta b {
  font-weight: 600;
}

.entry-meta time {
  font-size: 13.5px;
  color: var(--ink-3);
}

.opinion {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-top: 10px;
  padding: 12px 16px;
  border-radius: var(--r-md);
  background: var(--subtle);
  color: var(--ink-2);
}

.opinion.step-APPROVE {
  background: var(--success-soft);
  color: var(--success);
}

.opinion.step-RETURN {
  background: var(--danger-soft);
  color: var(--danger);
}

.opinion > .el-icon {
  flex: none;
  margin-top: 3px;
}

.opinion-copy {
  min-width: 0;
}

.opinion strong {
  font-size: 14px;
  font-weight: 700;
}

.opinion p {
  margin-top: 2px;
  font-size: 15px;
  line-height: 1.7;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: var(--ink);
}

.pending-note {
  margin-top: 10px;
  font-size: 14px;
  color: var(--warning);
}

.created-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  font-size: 14.5px;
  color: var(--ink-3);
}

.created-line time {
  font-size: 13.5px;
}

@media (max-width: 600px) {
  .round-title small {
    width: 100%;
    margin-left: 0;
  }
}
</style>
