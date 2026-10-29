<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { approveRequest, fetchApproval, returnRequest } from '@/api/approvals'
import AppIcon from '@/components/AppIcon.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import ApproveDialog from '@/components/approvals/ApproveDialog.vue'
import CustomerTargetSummary from '@/components/approvals/CustomerTargetSummary.vue'
import { useAsync } from '@/composables/useAsync'
import { ACTION_LABELS, targetRoute, targetTypeLabel } from '@/config/approvals'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'
import { notify } from '@/utils/notify'

// 申請詳情（APR-01）：申請資訊、送審內容、警示、歷次意見，以及核准／退回。
// 依 12 號文件：核准頁要顯示建立者、本輪送審者、重要資料、警示及歷次意見。
const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const approvalId = computed(() => Number(route.params.id))

const { data: detail, isLoading, error, reload } = useAsync(() => fetchApproval(approvalId.value))

const request = computed(() => detail.value?.request)
const isPending = computed(() => request.value?.status === 'PENDING')
const targetLink = computed(() =>
  request.value ? targetRoute(request.value.targetType, request.value.targetId) : null,
)
const showCustomer = computed(
  () => request.value?.targetType === 'CUSTOMER' && authStore.hasPermission('CUSTOMER_VIEW'),
)

// 核准、退回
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
    router.push({ name: 'approvals' })
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const onApprove = (comment) =>
  run(
    () => approveRequest(approvalId.value, { comment: comment || null }),
    `已核准「${request.value.targetLabel}」`,
  )
const onReturn = (comment) =>
  run(() => returnRequest(approvalId.value, { comment }), `已退回「${request.value.targetLabel}」`)

const dialogProps = (name) => ({
  open: openDialog.value === name,
  'onUpdate:open': (value) => (openDialog.value = value ? name : ''),
})
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="request">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'approvals' }">核准作業</RouterLink>
          <span aria-hidden="true">›</span>
          <span aria-current="page">{{ request.targetLabel }}</span>
        </nav>
        <h1>
          {{ request.targetLabel }}
          <span class="type-tag">{{ targetTypeLabel(request.targetType) }}</span>
          <StatusTag map="approval" :code="request.status" />
        </h1>
      </header>

      <div v-if="detail.warnings.length" class="banner warn" role="alert">
        <AppIcon name="alert" :size="18" />
        <ul>
          <li v-for="w in detail.warnings" :key="w">{{ w }}</li>
        </ul>
      </div>

      <section class="card info" aria-labelledby="request-title">
        <div class="info-head">
          <h2 id="request-title" class="section-title">申請資訊</h2>
          <div v-if="isPending" class="actions">
            <button type="button" class="btn-quiet" @click="open('return')">
              <AppIcon name="ret" :size="15" />退回
            </button>
            <button type="button" class="btn btn-primary" @click="open('approve')">
              <span class="lead"><AppIcon name="check" :size="15" />核准</span>
            </button>
          </div>
        </div>
        <dl class="facts">
          <div>
            <dt>建立者</dt>
            <dd>{{ request.targetCreator?.name ?? '—' }}</dd>
          </div>
          <div>
            <dt>本輪送審者</dt>
            <dd>{{ request.submitter?.name ?? '—' }}</dd>
          </div>
          <div>
            <dt>送審時間</dt>
            <dd class="mono">{{ formatDateTime(request.submittedAt) }}</dd>
          </div>
          <div>
            <dt>輪次</dt>
            <dd class="mono">第 {{ request.roundNo }} 輪</dd>
          </div>
        </dl>
      </section>

      <section class="card" aria-labelledby="target-title">
        <div class="card-head">
          <h3 id="target-title"><AppIcon name="doc" />送審內容</h3>
          <RouterLink v-if="targetLink" :to="targetLink" class="link">查看完整資料 ↗</RouterLink>
        </div>
        <CustomerTargetSummary v-if="showCustomer" :customer-id="request.targetId" />
        <p v-else class="empty">
          {{ targetTypeLabel(request.targetType) }}：{{ request.targetLabel }}
        </p>
      </section>

      <section class="card" aria-labelledby="history-title">
        <div class="card-head">
          <h3 id="history-title"><AppIcon name="clock" />歷次意見</h3>
        </div>
        <ol class="history">
          <li v-for="a in detail.actions" :key="a.id">
            <div class="who">
              <b>{{ ACTION_LABELS[a.actionType] ?? a.actionType }}</b>
              <span>{{ a.actor?.name ?? '—' }}</span>
              <span class="mono">{{ formatDateTime(a.createdAt) }}</span>
            </div>
            <p v-if="a.comment" class="comment">{{ a.comment }}</p>
          </li>
          <li v-if="!detail.actions.length" class="empty">—</li>
        </ol>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
  </div>

  <ApproveDialog
    v-bind="dialogProps('approve')"
    :target-label="request?.targetLabel ?? ''"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="onApprove"
  />
  <ReasonDialog
    v-bind="dialogProps('return')"
    title="退回申請"
    :description="`退回後「${request?.targetLabel ?? ''}」會回到建立者手上修改，修改後可以重新送審。`"
    confirm-label="確認退回"
    placeholder="請說明需要修改的地方"
    danger
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="onReturn"
  />
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding-top: 2px;
}

.page-head {
  min-height: var(--bar-h);
  padding: 2px var(--tools-w) 0 4px;
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--ink-3);
}

.crumb a {
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.crumb a:hover {
  text-decoration: underline;
}

.page-head h1 {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  margin-top: 4px;
  font-size: 24px;
  font-weight: 800;
  color: var(--accent-strong);
}

.type-tag {
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--info-soft);
  font-size: 13px;
  font-weight: 600;
  color: var(--accent-strong);
}

.banner {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  padding: 14px 18px;
  border-radius: var(--r-lg);
  font-size: 13.5px;
  line-height: 1.6;
}

.banner.warn {
  background: var(--warning-soft);
}

.banner .icon {
  flex: none;
  margin-top: 2px;
  color: var(--warning);
}

.banner ul {
  margin: 0;
  padding-left: 18px;
}

.info {
  padding: 20px 24px 22px;
}

.info-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 20px;
}

.section-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.actions .btn {
  min-width: 0;
  justify-content: center;
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.facts {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 18px 28px;
  margin: 18px 0 0;
  padding-top: 18px;
  border-top: 1px solid var(--line-soft);
}

.facts dt {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
}

.link {
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.link:hover {
  text-decoration: underline;
}

.empty {
  padding: 18px 20px;
  color: var(--ink-3);
}

.history {
  margin: 0;
  padding: 8px 20px 16px;
  list-style: none;
}

.history li {
  padding: 12px 0;
  border-bottom: 1px solid var(--line-soft);
}

.history li:last-child {
  border-bottom: 0;
}

.who {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  font-size: 14px;
  color: var(--ink-2);
}

.who b {
  color: var(--ink);
}

.comment {
  margin-top: 4px;
  font-size: 14px;
  color: var(--ink);
}

.state {
  padding: 40px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

@media (max-width: 640px) {
  .facts {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
