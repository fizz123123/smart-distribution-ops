<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { approveRequest, fetchApproval, returnRequest } from '@/api/approvals'
import AppIcon from '@/components/AppIcon.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import ApproveDialog from '@/components/approvals/ApproveDialog.vue'
import CompanyItemTargetSummary from '@/components/approvals/CompanyItemTargetSummary.vue'
import CustomerItemMappingTargetSummary from '@/components/approvals/CustomerItemMappingTargetSummary.vue'
import CustomerPriceTargetSummary from '@/components/approvals/CustomerPriceTargetSummary.vue'
import CustomerTargetSummary from '@/components/approvals/CustomerTargetSummary.vue'
import SupplierTargetSummary from '@/components/approvals/SupplierTargetSummary.vue'
import { useAsync } from '@/composables/useAsync'
import { actionLabel, isRejectOnly, targetRoute, targetTypeLabel } from '@/config/approvals'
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
const showSupplier = computed(
  () => request.value?.targetType === 'SUPPLIER' && authStore.hasPermission('SUPPLIER_VIEW'),
)
const showCompanyItem = computed(
  () =>
    request.value?.targetType === 'COMPANY_ITEM' && authStore.hasPermission('COMPANY_ITEM_VIEW'),
)
const showMapping = computed(
  () =>
    request.value?.targetType === 'CUSTOMER_ITEM_MAPPING' &&
    authStore.hasPermission('CUSTOMER_ITEM_MAPPING_VIEW'),
)
const showPrice = computed(
  () =>
    request.value?.targetType === 'CUSTOMER_PRICE' &&
    authStore.hasPermission('CUSTOMER_PRICE_VIEW'),
)
// 價格只能駁回（作廢），其他類型是退回（可修改後重新送審）
const returnWord = computed(() => (isRejectOnly(request.value?.targetType) ? '駁回' : '退回'))

// 核准、退回：都先跳視窗。核准意見選填並再確認一次；退回（價格為駁回）原因必填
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
  run(
    () => returnRequest(approvalId.value, { comment }),
    `已${returnWord.value}「${request.value.targetLabel}」`,
  )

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
          <span aria-current="page">申請詳情</span>
        </nav>
        <h1>
          {{ request.targetLabel }}
          <span class="type-tag">{{ targetTypeLabel(request.targetType) }}</span>
          <StatusTag map="approval" :code="request.status" />
        </h1>
      </header>

      <!-- 一個框撐滿寬度，裡面用灰線分區：左邊送審內容；右邊送審紀錄、歷次意見；最下面按鈕。螢幕窄時改成上下排 -->
      <section class="card review-card" aria-label="申請內容">
        <div class="columns">
          <div class="main" aria-labelledby="target-title">
            <div class="part-head">
              <h3 id="target-title">送審內容</h3>
              <RouterLink v-if="targetLink" :to="targetLink" class="link"
                >查看完整資料 ↗</RouterLink
              >
            </div>
            <CustomerTargetSummary v-if="showCustomer" :customer-id="request.targetId" />
            <SupplierTargetSummary v-else-if="showSupplier" :supplier-id="request.targetId" />
            <CompanyItemTargetSummary v-else-if="showCompanyItem" :item-id="request.targetId" />
            <CustomerItemMappingTargetSummary
              v-else-if="showMapping"
              :mapping-id="request.targetId"
            />
            <CustomerPriceTargetSummary v-else-if="showPrice" :price-id="request.targetId" />
            <p v-else class="empty">
              {{ targetTypeLabel(request.targetType) }}：{{ request.targetLabel }}
            </p>
            <!-- 後端提示（例如核准後會取代目前價格）一律放在送審內容最下方，紅字 -->
            <ul v-if="detail.warnings.length" class="warnings" role="alert">
              <li v-for="w in detail.warnings" :key="w">
                <AppIcon name="alert" :size="15" />{{ w }}
              </li>
            </ul>
          </div>

          <div class="side">
            <div class="part" aria-labelledby="request-title">
              <h3 id="request-title" class="part-title">送審紀錄</h3>
              <dl class="request-info">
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
                  <dd>第 {{ request.roundNo }} 輪</dd>
                </div>
              </dl>
            </div>
            <div class="part" aria-labelledby="history-title">
              <h3 id="history-title" class="part-title">歷次意見</h3>
              <ol class="history">
                <li v-for="a in detail.actions" :key="a.id">
                  <div class="who">
                    <b>{{ actionLabel(a.actionType, request.targetType) }}</b>
                    <span>{{ a.actor?.name ?? '—' }}</span>
                    <span class="mono">{{ formatDateTime(a.createdAt) }}</span>
                  </div>
                  <p v-if="a.comment" class="comment">{{ a.comment }}</p>
                </li>
                <li v-if="!detail.actions.length" class="empty">—</li>
              </ol>
            </div>
          </div>
        </div>

        <div v-if="isPending" class="foot">
          <button type="button" class="btn-quiet" @click="open('return')">
            <AppIcon name="ret" :size="15" />{{ returnWord }}
          </button>
          <button type="button" class="btn btn-primary" @click="open('approve')">
            <span class="lead"><AppIcon name="check" :size="15" />核准</span>
          </button>
        </div>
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
    :title="`${returnWord}申請`"
    :description="
      isRejectOnly(request?.targetType)
        ? '駁回後這筆價格作廢，業務需要重新新增價格。'
        : `退回後「${request?.targetLabel ?? ''}」會回到建立者手上修改，修改後可以重新送審。`
    "
    :confirm-label="`確認${returnWord}`"
    :placeholder="isRejectOnly(request?.targetType) ? '請說明駁回原因' : '請說明需要修改的地方'"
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

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.columns {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.main {
  min-width: 0;
  padding-bottom: 12px;
  border-right: 1px solid var(--line-soft);
}

.warnings {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 10px 24px 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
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

.part-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 18px 24px 0;
}

.main h3,
.part-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--ink);
}

.side {
  display: flex;
  flex-direction: column;
}

.part {
  padding: 18px 24px 20px;
}

.part + .part {
  border-top: 1px solid var(--line-soft);
}

.foot {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
  padding: 14px 24px;
  border-top: 1px solid var(--line-soft);
}

.foot .btn {
  min-width: 0;
}

@media (max-width: 1100px) {
  .columns {
    grid-template-columns: minmax(0, 1fr);
  }

  .main {
    border-right: 0;
    border-bottom: 1px solid var(--line-soft);
  }
}

.request-info {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 24px;
  margin: 0;
  padding-top: 18px;
}

/* 跟送審內容的欄位同一種寫法：標籤在上、值在下 */
.request-info dt {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--ink-3);
}

.request-info dd {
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
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

.history li {
  padding: 14px 0;
  border-bottom: 1px solid var(--line-soft);
  line-height: 1.7;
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
  margin-top: 8px;
  padding: 10px 14px;
  border-radius: var(--r-md);
  background: rgba(105, 176, 172, 0.1);
  font-size: 14px;
  line-height: 1.7;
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
</style>
