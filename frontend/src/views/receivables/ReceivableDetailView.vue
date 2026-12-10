<script setup>
import { computed, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { fetchReceivable } from '@/api/receivables'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import ReceivableConfirmDialog from '@/components/receivables/ReceivableConfirmDialog.vue'
import ReceivableInvoiceDialog from '@/components/receivables/ReceivableInvoiceDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { paymentTermLabel } from '@/config/customers'
import { receivableActions, receivableSteps } from '@/config/receivables'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime, formatMoney } from '@/utils/format'
import { notify } from '@/utils/notify'

// 應收帳款詳情（FIN-01）：進度條、金額、應收內容（基本資料與出貨明細）、收款紀錄。版面同出貨單詳情。
// 金額都由後端計算：表頭含稅、明細未稅；已收與未收餘額已扣掉作廢的收款。
// 財務沒有查看出貨單、銷售單的權限，DO、SO 編號只有能看的人可以點。登錄收款在收款單頁做。
const route = useRoute()
const authStore = useAuthStore()
const receivableId = computed(() => Number(route.params.id))
const canViewCustomers = authStore.hasPermission('CUSTOMER_VIEW')
const canViewDeliveryOrders = authStore.hasPermission('DO_VIEW')
const canViewOrders = authStore.hasPermission('SO_VIEW')
const canViewPayments = authStore.hasPermission('PAYMENT_VIEW')

const {
  data: receivable,
  isLoading,
  error,
  reload,
} = useAsync(() => fetchReceivable(receivableId.value))
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => receivableActions(receivable.value, authStore))
const steps = computed(() => (receivable.value ? receivableSteps(receivable.value) : []))

// 標題下的提示：待確認說明下一步；逾期與即將到期依後端的 dueStatus
const statusNotice = computed(() =>
  receivable.value?.status === 'PENDING_CONFIRMATION'
    ? '出貨已過帳，金額已鎖定。請核對金額並填入外部發票後確認應收。'
    : '',
)
const dueNotice = computed(() => {
  const r = receivable.value
  if (r?.dueStatus === 'OVERDUE') {
    return { tone: 'danger', text: `已逾期：收款期限 ${formatDate(r.dueDate)}，尚有未收餘額。` }
  }
  if (r?.dueStatus === 'DUE_SOON') {
    return { tone: 'warning', text: `即將到期：收款期限 ${formatDate(r.dueDate)}。` }
  }
  return null
})

const confirmDialog = ref(null)
const invoiceDialog = ref(null)

function handleConfirmed(saved) {
  receivable.value = saved
  notify.success(`${saved.receivableNumber} 已確認應收`)
}

function handleCorrected(saved) {
  receivable.value = saved
  notify.success(`${saved.receivableNumber} 的發票已更正`)
}

const qty = (value) => (value === null || value === undefined ? '—' : formatFactor(value))
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="receivable">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'receivables' }">應收帳款</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ receivable.receivableNumber }}</span>
        </nav>
        <h1>
          <span class="mono">{{ receivable.receivableNumber }}</span>
          <StatusTag map="receivable" :code="receivable.status" />
        </h1>
        <p v-if="statusNotice" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
        <p v-if="dueNotice" class="notice" :class="dueNotice.tone" role="status">
          <AppIcon name="alert" :size="15" />{{ dueNotice.text }}
        </p>
      </header>

      <!-- 進度條：出貨過帳 → 確認應收 → 結清 -->
      <ol class="card steps" aria-label="應收進度">
        <li
          v-for="(s, i) in steps"
          :key="s.key"
          class="step"
          :class="s.state"
          :aria-current="s.state === 'current' ? 'step' : undefined"
        >
          <span class="dot" aria-hidden="true">
            <template v-if="s.state === 'done'">✓</template>
            <template v-else>{{ i + 1 }}</template>
          </span>
          <span class="step-name">{{ s.label }}</span>
          <span v-if="s.time" class="step-time mono">{{ formatDateTime(s.time) }}</span>
          <span v-else-if="s.note" class="step-time">{{ s.note }}</span>
        </li>
      </ol>

      <!-- 金額：含稅總額、已收、未收餘額，都是後端的值 -->
      <section class="card amounts" aria-label="金額">
        <div>
          <span class="amount-label">含稅總額</span>
          <span class="amount mono">{{ formatMoney(receivable.totalAmount) }}</span>
          <span class="amount-note mono"
            >未稅 {{ formatMoney(receivable.untaxedAmount) }} ＋ 稅額
            {{ formatMoney(receivable.taxAmount) }}</span
          >
        </div>
        <div>
          <span class="amount-label">已收</span>
          <span class="amount mono">{{ formatMoney(receivable.paidAmount) }}</span>
        </div>
        <div class="balance">
          <span class="amount-label">未收餘額</span>
          <span class="amount mono" :class="dueNotice?.tone">{{
            formatMoney(receivable.balance)
          }}</span>
        </div>
      </section>

      <!-- 應收內容：基本資料與出貨明細排成同一張單 -->
      <section class="card sheet-card" aria-labelledby="sheet-title">
        <div class="info-head">
          <h2 id="sheet-title" class="section-title">應收內容</h2>
          <div class="actions">
            <button
              v-if="actions.correctInvoice"
              type="button"
              class="btn-quiet"
              @click="invoiceDialog.open(receivable)"
            >
              <AppIcon name="edit" :size="15" />更正發票
            </button>
            <button
              v-if="actions.confirm"
              type="button"
              class="btn btn-primary"
              @click="confirmDialog.open(receivable)"
            >
              <span class="lead"><AppIcon name="check" :size="15" />確認應收</span>
            </button>
          </div>
        </div>

        <table class="sheet head-sheet">
          <caption class="sr-only">
            應收基本資料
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
                  :to="{ name: 'customerDetail', params: { id: receivable.customer.id } }"
                  class="doc-link"
                >
                  {{ receivable.customer.name }}
                </RouterLink>
                <template v-else>{{ receivable.customer.name }}</template>
                <span class="mono sub">{{ receivable.customer.customerCode }}</span>
              </td>
              <th scope="row">付款條件</th>
              <td>{{ paymentTermLabel(receivable.paymentTerm) }}</td>
            </tr>
            <tr>
              <th scope="row">出貨單</th>
              <td>
                <RouterLink
                  v-if="canViewDeliveryOrders"
                  :to="{ name: 'deliveryOrderDetail', params: { id: receivable.deliveryOrder.id } }"
                  class="doc-link mono"
                >
                  {{ receivable.deliveryOrder.doNumber }}
                </RouterLink>
                <span v-else class="mono">{{ receivable.deliveryOrder.doNumber }}</span>
              </td>
              <th scope="row">實際出貨日</th>
              <td class="mono">{{ formatDate(receivable.deliveryOrder.actualShipmentDate) }}</td>
            </tr>
            <tr>
              <th scope="row">銷售訂單</th>
              <td>
                <RouterLink
                  v-if="canViewOrders"
                  :to="{ name: 'salesOrderDetail', params: { id: receivable.salesOrder.id } }"
                  class="doc-link mono"
                >
                  {{ receivable.salesOrder.soNumber }}
                </RouterLink>
                <span v-else class="mono">{{ receivable.salesOrder.soNumber }}</span>
              </td>
              <th scope="row">收款期限</th>
              <td class="mono" :class="dueNotice?.tone">{{ formatDate(receivable.dueDate) }}</td>
            </tr>
            <tr>
              <th scope="row">發票號碼</th>
              <td class="mono">{{ receivable.externalInvoice?.number ?? '—' }}</td>
              <th scope="row">發票日期</th>
              <td class="mono">{{ formatDate(receivable.externalInvoice?.date) }}</td>
            </tr>
            <tr>
              <th scope="row">確認者</th>
              <td>{{ receivable.confirmation?.by?.name ?? '—' }}</td>
              <th scope="row">確認時間</th>
              <td class="mono">{{ formatDateTime(receivable.confirmation?.at) }}</td>
            </tr>
          </tbody>
        </table>

        <p class="head-note">數量以銷售訂單單位顯示；明細金額為未稅</p>
        <div class="sheet-wrap">
          <table class="sheet">
            <caption class="sr-only">
              出貨明細
            </caption>
            <thead>
              <tr>
                <th scope="col" class="no">#</th>
                <th scope="col">公司料號・品名</th>
                <th scope="col">客戶料號</th>
                <th scope="col" class="num">出貨量</th>
                <th scope="col" class="num">未稅單價</th>
                <th scope="col" class="num">未稅小計</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in receivable.lines" :key="l.id">
                <td class="no mono">{{ l.lineNo }}</td>
                <td>
                  {{ l.itemName }}
                  <span class="mono sub">{{ l.itemCode }}</span>
                </td>
                <td class="mono">{{ l.customerItemCode }}</td>
                <td class="num">
                  <span class="mono">{{ qty(l.quantity) }}</span>
                  {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num mono">{{ formatMoney(l.unitPriceExcludingTax) }}</td>
                <td class="num mono">{{ formatMoney(l.lineAmountExcludingTax) }}</td>
              </tr>
            </tbody>
            <tfoot>
              <tr>
                <th scope="row" colspan="5">未稅合計</th>
                <td class="num mono">{{ formatMoney(receivable.untaxedAmount) }}</td>
              </tr>
              <tr>
                <th scope="row" colspan="5">稅額</th>
                <td class="num mono">{{ formatMoney(receivable.taxAmount) }}</td>
              </tr>
              <tr class="grand">
                <th scope="row" colspan="5">含稅總額</th>
                <td class="num mono">{{ formatMoney(receivable.totalAmount) }}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      </section>

      <!-- 收款紀錄：哪些收款單核銷了這筆應收；作廢的收款也列出，但不算進已收 -->
      <section class="card sheet-card" aria-labelledby="payments-title">
        <h2 id="payments-title" class="section-title list-title">收款紀錄</h2>
        <div class="sheet-wrap">
          <table class="sheet">
            <caption class="sr-only">
              收款紀錄
            </caption>
            <thead>
              <tr>
                <th scope="col">收款編號</th>
                <th scope="col">收款日</th>
                <th scope="col" class="num">沖銷金額</th>
                <th scope="col">狀態</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="a in receivable.allocations"
                :key="a.paymentId"
                :class="{ voided: a.paymentStatus === 'VOIDED' }"
              >
                <td>
                  <RouterLink
                    v-if="canViewPayments"
                    :to="{ name: 'paymentDetail', params: { id: a.paymentId } }"
                    class="doc-link mono"
                  >
                    {{ a.paymentNumber }}
                  </RouterLink>
                  <span v-else class="mono">{{ a.paymentNumber }}</span>
                </td>
                <td class="mono">{{ formatDate(a.receivedDate) }}</td>
                <td class="num mono amount-cell">{{ formatMoney(a.allocatedAmount) }}</td>
                <td><StatusTag map="payment" :code="a.paymentStatus" /></td>
              </tr>
              <tr v-if="!receivable.allocations?.length">
                <td colspan="4" class="empty">尚無收款紀錄</td>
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

  <ReceivableConfirmDialog ref="confirmDialog" @saved="handleConfirmed" />
  <ReceivableInvoiceDialog ref="invoiceDialog" @saved="handleCorrected" />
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

.notice {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--accent);
}

.notice .icon {
  flex: none;
}

/* 逾期紅色、即將到期橘色 */
.danger {
  color: var(--danger) !important;
}

.warning {
  color: var(--warning) !important;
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

.list-title {
  margin-bottom: 12px;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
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

/* 進度條：圓點之間用線連起來，走過的線是綠色（同出貨單） */
.steps {
  display: flex;
  margin: 0;
  padding: 18px 12px 16px;
  list-style: none;
}

.step {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  text-align: center;
}

.step + .step::before {
  content: '';
  position: absolute;
  top: 14px;
  right: calc(50% + 20px);
  left: calc(-50% + 20px);
  height: 3px;
  border-radius: 2px;
  background: var(--line);
}

.step.done::before,
.step.current::before {
  background: var(--success);
}

.dot {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border: 2px solid var(--line);
  border-radius: 50%;
  background: var(--card);
  font-size: 13px;
  font-weight: 700;
  color: var(--ink-3);
}

.step.done .dot {
  border-color: var(--success);
  background: var(--success);
  color: #fff;
}

.step.current .dot {
  border-color: var(--accent);
  color: var(--accent);
}

.step-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.step.current .step-name {
  color: var(--accent);
}

.step-time {
  font-size: 12px;
  color: var(--ink-3);
}

/* 金額：三格並排，未收餘額最醒目 */
.amounts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  padding: 16px 24px;
}

.amounts > div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 0 16px;
}

.amounts > div + div {
  border-left: 1px solid var(--line-soft);
}

.amount-label {
  font-size: 12.5px;
  color: var(--ink-3);
}

.amount {
  font-size: 20px;
  font-weight: 700;
  color: var(--ink);
}

.balance .amount {
  font-size: 22px;
  font-weight: 800;
  color: var(--accent-strong);
}

.amount-note {
  font-size: 12px;
  color: var(--ink-3);
}

/* 應收內容：格線表格，同出貨單內容 */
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

.sheet .no {
  width: 44px;
  text-align: center;
}

.sheet .num {
  text-align: right;
  white-space: nowrap;
}

.sheet tfoot th {
  text-align: right;
}

.sheet .grand th,
.sheet .grand td {
  font-weight: 800;
  color: var(--ink);
}

/* 作廢的收款：灰色、金額加刪除線 */
.sheet .voided td {
  color: var(--ink-3);
}

.sheet .voided .amount-cell {
  text-decoration: line-through;
}

.sheet .empty {
  padding: 20px 10px;
  text-align: center;
  color: var(--ink-3);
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

  .amounts {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }

  .amounts > div + div {
    border-left: 0;
  }
}
</style>
