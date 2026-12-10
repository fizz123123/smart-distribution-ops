<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { fetchPayment, voidPayment } from '@/api/payments'
import AppIcon from '@/components/AppIcon.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useAsync } from '@/composables/useAsync'
import { paymentActions, paymentMethodLabel } from '@/config/payments'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime, formatMoney } from '@/utils/format'
import { notify } from '@/utils/notify'

// 收款單詳情（FIN-02）：收款資料與沖銷明細。收款建立即確認，沒有進度條。
// 作廢只限財務主管；作廢後沖銷明細仍列出，但已不算進應收的已收金額（灰色、刪除線）。
// 財務沒有查看出貨單的權限，DO 編號只顯示文字。
const route = useRoute()
const authStore = useAuthStore()
const paymentId = computed(() => Number(route.params.id))
const canViewCustomers = authStore.hasPermission('CUSTOMER_VIEW')
const canViewReceivables = authStore.hasPermission('RECEIVABLE_VIEW')

const { data: payment, isLoading, error, reload } = useAsync(() => fetchPayment(paymentId.value))

const actions = computed(() => paymentActions(payment.value, authStore))
const isVoided = computed(() => payment.value?.status === 'VOIDED')
const receivableNumbers = computed(() =>
  (payment.value?.allocations ?? []).map((a) => a.receivableNumber).join('、'),
)

// 作廢要填原因
const isVoidOpen = ref(false)
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function openVoid() {
  commandError.value = null
  isVoidOpen.value = true
}

async function confirmVoid(reason) {
  isSubmitting.value = true
  commandError.value = null
  try {
    payment.value = await voidPayment(paymentId.value, { reason, version: payment.value.version })
    isVoidOpen.value = false
    notify.success(`${payment.value.paymentNumber} 已作廢`)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="payment">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'payments' }">收款單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ payment.paymentNumber }}</span>
        </nav>
        <h1>
          <span class="mono">{{ payment.paymentNumber }}</span>
          <StatusTag map="payment" :code="payment.status" />
        </h1>
        <p v-if="payment.voidance" class="closure">
          已作廢：{{ payment.voidance.reason }}
          <span class="sub"
            >{{ payment.voidance.by?.name ?? '—' }}・{{ formatDateTime(payment.voidance.at) }}</span
          >
        </p>
      </header>

      <section class="card sheet-card" aria-labelledby="sheet-title">
        <div class="info-head">
          <h2 id="sheet-title" class="section-title">收款內容</h2>
          <div class="actions">
            <button v-if="actions.void" type="button" class="btn-quiet" @click="openVoid">
              <AppIcon name="trash" :size="15" />作廢
            </button>
          </div>
        </div>

        <table class="sheet head-sheet">
          <caption class="sr-only">
            收款基本資料
          </caption>
          <colgroup>
            <col class="key" />
            <col />
            <col class="key" />
            <col />
          </colgroup>
          <tbody>
            <tr>
              <th scope="row">客戶</th>
              <td>
                <RouterLink
                  v-if="canViewCustomers"
                  :to="{ name: 'customerDetail', params: { id: payment.customer.id } }"
                  class="doc-link"
                >
                  {{ payment.customer.name }}
                </RouterLink>
                <template v-else>{{ payment.customer.name }}</template>
                <span class="mono sub">{{ payment.customer.customerCode }}</span>
              </td>
              <th scope="row">收款金額</th>
              <td class="mono amount">{{ formatMoney(payment.amount) }}</td>
            </tr>
            <tr>
              <th scope="row">收款日</th>
              <td class="mono">{{ formatDate(payment.receivedDate) }}</td>
              <th scope="row">收款方式</th>
              <td>{{ paymentMethodLabel(payment.method) }}</td>
            </tr>
            <tr>
              <th scope="row">參考號碼</th>
              <td class="mono">{{ payment.referenceNumber || '—' }}</td>
              <th scope="row">登錄人</th>
              <td>
                {{ payment.createdBy?.name ?? '—' }}
                <span class="mono sub">{{ formatDateTime(payment.createdAt) }}</span>
              </td>
            </tr>
          </tbody>
        </table>

        <p class="head-note">
          {{
            isVoided
              ? '收款單已作廢，以下沖銷已失效，應收帳款的未收餘額已恢復'
              : '此收款單沖銷的應收帳款'
          }}
        </p>
        <div class="sheet-wrap">
          <table class="sheet">
            <caption class="sr-only">
              沖銷明細
            </caption>
            <thead>
              <tr>
                <th scope="col">應收編號</th>
                <th scope="col">DO 編號</th>
                <th scope="col" class="num">沖銷金額</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="a in payment.allocations"
                :key="a.receivableId"
                :class="{ voided: isVoided }"
              >
                <td>
                  <RouterLink
                    v-if="canViewReceivables"
                    :to="{ name: 'receivableDetail', params: { id: a.receivableId } }"
                    class="doc-link mono"
                  >
                    {{ a.receivableNumber }}
                  </RouterLink>
                  <span v-else class="mono">{{ a.receivableNumber }}</span>
                  <StatusTag v-if="isVoided" label="已失效" tone="neutral" class="lapsed" />
                </td>
                <td class="mono">{{ a.doNumber }}</td>
                <td class="num mono amount-cell">{{ formatMoney(a.allocatedAmount) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state page-placeholder">
      <span class="loading-hint">載入中…</span>
    </p>
  </div>

  <ReasonDialog
    v-model:open="isVoidOpen"
    :title="`作廢 ${payment?.paymentNumber ?? ''}`"
    :description="`作廢後，此收款單沖銷的 ${receivableNumbers} 將恢復未收餘額，且無法復原。`"
    confirm-label="確認作廢"
    placeholder="請說明作廢原因，例如：金額登錄錯誤"
    danger
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="confirmVoid"
  />
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
  padding-top: 2px;
}

.page-head {
  min-height: var(--bar-h);
  padding: 0 var(--tools-w) 0 4px;
}

/* 頁面位置：和右上角的重新整理、通知同一個高度（工具列高 --bar-h，圖示置中），字也放大到差不多 */
.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  box-sizing: border-box;
  min-height: 44px;
  padding-top: 12px;
  font-size: 15px;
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
  margin-top: 8px;
  font-size: 24px;
  font-weight: 800;
  color: var(--accent-strong);
}

.closure {
  margin-top: 4px;
  font-size: 13.5px;
  color: var(--ink-2);
}

.info-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 20px;
  padding-bottom: 16px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--line-soft);
}

.section-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}

/* 收款內容：格線表格，同出貨單內容 */
.sheet-card {
  padding: 20px 24px 22px;
}

.sheet-wrap {
  overflow-x: auto;
}

.sheet {
  width: 100%;
  border-collapse: collapse;
  font-size: 14px;
}

.sheet th,
.sheet td {
  padding: 8px 10px;
  border: 1px solid var(--line);
  color: var(--ink);
  text-align: left;
  overflow-wrap: anywhere;
}

.sheet th {
  font-weight: 500;
  color: var(--ink-3);
}

.head-sheet {
  table-layout: fixed;
}

.head-sheet .key {
  width: 112px;
}

.head-sheet th {
  white-space: nowrap;
}

.head-sheet th,
.sheet thead th {
  background: var(--subtle);
}

.head-sheet td {
  font-weight: 600;
}

.head-sheet .amount {
  font-size: 16px;
  font-weight: 800;
}

.sheet .num {
  text-align: right;
  white-space: nowrap;
}

/* 作廢後的沖銷：灰色、金額加刪除線 */
.sheet .voided td {
  color: var(--ink-3);
}

.sheet .voided .amount-cell {
  text-decoration: line-through;
}

.lapsed {
  margin-left: 8px;
}

.head-note {
  margin: 16px 0 6px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.sub {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--ink-3);
}

.state {
  padding: 32px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

@media (max-width: 640px) {
  .head-sheet tr {
    display: grid;
    grid-template-columns: 112px minmax(0, 1fr);
  }
}
</style>
