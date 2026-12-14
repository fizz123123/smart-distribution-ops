<script setup>
import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'

import { approveRequest, fetchApproval, fetchApprovalHistory, returnRequest } from '@/api/approvals'
import AppIcon from '@/components/AppIcon.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import ApproveDialog from '@/components/approvals/ApproveDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { isRejectOnly, reviewKind } from '@/config/approvals'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'
import { notify } from '@/utils/notify'

// 詳情頁的「待核准」卡片：主管從核准作業點進來，直接在資料頁核准或退回，不另開申請頁。
// 標出這次審的是什麼：審核類別、第幾輪、送審者與建立者、上一輪的退回原因、後端警示。
// 父元件只在「待核准＋有這類核准權限」時放這張卡片；處理完回到核准作業，主管接著處理下一筆。
// 一頁可能有好幾張（例如商品本身和它的標準售價），預設插槽放這次審的內容，例如價格與生效日。
const props = defineProps({
  targetType: { type: String, required: true }, // 後端 ApprovalTargetType，例如 CUSTOMER
  targetId: { type: Number, required: true },
  targetLabel: { type: String, default: '' }, // 對話框與通知用的名稱
})

const emit = defineEmits(['decided'])

const authStore = useAuthStore()
const router = useRouter()

// 核准紀錄最後一筆是送審，代表最新一輪還在等核准；用它的申請編號取申請內容（含警示）
async function loadPending() {
  const history = await fetchApprovalHistory(props.targetType, props.targetId)
  const last = history.entries.at(-1)
  if (last?.actionType !== 'SUBMIT') return null
  const detail = await fetchApproval(last.approvalRequestId)
  const previousReturn = history.entries.findLast(
    (e) => e.actionType === 'RETURN' && e.approvalRequestId !== last.approvalRequestId,
  )
  return { ...detail, previousReturn }
}

const { data: review, error, reload } = useAsync(loadPending)

const request = computed(() => review.value?.request)
// 後端不讓建立者、送審者核准自己的資料；自己的就不顯示按鈕（送出時後端仍會再擋）
const isOwn = computed(() =>
  [request.value?.targetCreator?.id, request.value?.submitter?.id].includes(authStore.user?.id),
)
const titleId = computed(() => `review-title-${props.targetType}-${props.targetId}`)
const returnWord = computed(() => (isRejectOnly(props.targetType) ? '駁回' : '退回'))

const openDialog = ref('') // approve、return
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(name) {
  commandError.value = null
  openDialog.value = name
}

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    await command()
    openDialog.value = ''
    notify.success(message)
    emit('decided')
    router.push({ name: 'approvals' })
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const onApprove = (comment) =>
  run(
    () => approveRequest(request.value.id, { comment: comment || null }),
    `已核准「${props.targetLabel}」`,
  )
const onReturn = (comment) =>
  run(
    () => returnRequest(request.value.id, { comment }),
    `已${returnWord.value}「${props.targetLabel}」`,
  )

const dialogProps = (name) => ({
  open: openDialog.value === name,
  'onUpdate:open': (value) => (openDialog.value = value ? name : ''),
})
</script>

<template>
  <p v-if="error" class="card state error" role="alert">
    {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
  </p>

  <section
    v-else-if="request && request.status === 'PENDING'"
    class="card review"
    :aria-labelledby="titleId"
  >
    <div class="review-main">
      <h2 :id="titleId" class="review-title">
        <AppIcon name="check" :size="18" />待核准
        <span class="kind">{{ reviewKind(targetType, request.roundNo) }}</span>
      </h2>

      <div v-if="$slots.default" class="subject"><slot /></div>

      <dl class="meta">
        <div>
          <dt>送審</dt>
          <dd>
            {{ request.submitter?.name ?? '—' }}
            <span class="mono">{{ formatDateTime(request.submittedAt) }}</span>
          </dd>
        </div>
        <div>
          <dt>建立</dt>
          <dd>{{ request.targetCreator?.name ?? '—' }}</dd>
        </div>
      </dl>

      <!-- 重新送審時附上一輪的退回原因，方便對照這次有沒有改好 -->
      <div v-if="review.previousReturn" class="last-return">
        <span class="last-return-label">
          上次{{ returnWord }}原因（{{ review.previousReturn.actor?.name ?? '—' }}）
        </span>
        <p>{{ review.previousReturn.comment }}</p>
      </div>

      <ul v-if="review.warnings.length" class="warnings" role="alert">
        <li v-for="w in review.warnings" :key="w"><AppIcon name="alert" :size="15" />{{ w }}</li>
      </ul>
    </div>

    <div v-if="!isOwn" class="review-actions">
      <button type="button" class="btn-quiet" @click="open('return')">
        <AppIcon name="ret" :size="15" />{{ returnWord }}
      </button>
      <button type="button" class="btn btn-primary" @click="open('approve')">
        <span class="lead"><AppIcon name="check" :size="15" />核准</span>
      </button>
    </div>
  </section>

  <ApproveDialog
    v-bind="dialogProps('approve')"
    :target-label="targetLabel"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="onApprove"
  />
  <ReasonDialog
    v-bind="dialogProps('return')"
    :title="`${returnWord}申請`"
    :description="
      isRejectOnly(targetType)
        ? '駁回後此價格即作廢，業務須重新新增價格。'
        : `退回後「${targetLabel}」將交由建立者修改，修改後可重新送審。`
    "
    :confirm-label="`確認${returnWord}`"
    :placeholder="isRejectOnly(targetType) ? '請說明駁回原因' : '請說明需要修改的內容'"
    danger
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="onReturn"
  />
</template>

<style scoped>
.review {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px 24px;
  padding: 18px 24px;
}

.review-main {
  display: flex;
  flex: 1 1 420px;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.review-title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  font-size: 16.5px;
  font-weight: 700;
  color: var(--warning);
}

.kind {
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--warning-soft);
  font-size: 14px;
  font-weight: 600;
  color: var(--warning-strong);
}

.subject {
  font-size: 16px;
  font-weight: 600;
  color: var(--ink);
}

.meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 28px;
  margin: 0;
  font-size: 14.5px;
}

.meta > div {
  display: flex;
  gap: 8px;
}

.meta dt {
  color: var(--ink-3);
}

.meta dd {
  display: flex;
  gap: 10px;
  margin: 0;
  color: var(--ink);
}

.meta .mono {
  color: var(--ink-2);
}

.last-return {
  padding: 10px 14px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  font-size: 14.5px;
  line-height: 1.6;
  color: var(--ink);
}

.last-return-label {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--danger);
}

.last-return p {
  white-space: pre-line;
  overflow-wrap: anywhere;
}

.warnings {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 14px;
  font-weight: 600;
  color: var(--danger);
}

.warnings li {
  display: flex;
  align-items: flex-start;
  gap: 6px;
}

.warnings .icon {
  flex: none;
  margin-top: 2px;
}

.review-actions {
  display: flex;
  gap: 10px;
  margin-left: auto;
}

.review-actions .btn {
  min-width: 0;
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.state {
  padding: 24px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}
</style>
