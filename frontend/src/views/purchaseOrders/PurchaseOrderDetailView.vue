<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { fetchMyPendingApprovals } from '@/api/approvals'
import {
  cancelPurchaseOrder,
  cancelPurchaseOrderDraft,
  closePurchaseOrderShort,
  downloadPurchaseOrderDocument,
  fetchPurchaseOrder,
  submitPurchaseOrder,
} from '@/api/purchaseOrders'
import { fetchSuppliers } from '@/api/suppliers'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import PurchaseOrderFormDialog from '@/components/purchaseOrders/PurchaseOrderFormDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { purchaseOrderActions, purchaseOrderSteps } from '@/config/purchaseOrders'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime, formatMoney } from '@/utils/format'
import { notify } from '@/utils/notify'

// 採購單詳情（PUR-02）：進度條、採購單內容（基本資料與明細同一張單）、收貨進度與收貨紀錄。
// 版面同銷售訂單詳情。核准與退回走核准作業；待核准時給有權核准的人一個「前往核准」連結。
const route = useRoute()
const authStore = useAuthStore()
const poId = computed(() => Number(route.params.id))

const { data: po, isLoading, error, reload } = useAsync(() => fetchPurchaseOrder(poId.value))
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => purchaseOrderActions(po.value, authStore))
const isDraftLike = computed(() => ['DRAFT', 'RETURNED'].includes(po.value?.status))
const steps = computed(() => (po.value ? purchaseOrderSteps(po.value) : []))
const canViewOrders = authStore.hasPermission('SO_VIEW')
const canViewReceipts = authStore.hasPermission('GOODS_RECEIPT_VIEW')

// 待核准時，找出這張採購單對應的核准申請（只有有權核准的人查得到）
const { data: pendingPage, reload: loadPending } = useAsync(
  () => fetchMyPendingApprovals({ page: 0, size: 100 }),
  { immediate: false },
)
const approvalId = computed(
  () =>
    pendingPage.value?.content.find(
      (r) => r.targetType === 'PURCHASE_ORDER' && r.targetId === poId.value,
    )?.id ?? null,
)

watch(
  () => po.value?.status,
  (status) => {
    if (status === 'PENDING_APPROVAL' && actions.value.approve) loadPending()
  },
)

// 編輯對話框的選項（已啟用的供應商），按［編輯］時才取
const { data: supplierPage, reload: loadSuppliers } = useAsync(
  () => fetchSuppliers({ status: 'ACTIVE', page: 0, size: 100 }),
  { immediate: false },
)

const formDialog = ref(null)

function openEdit() {
  loadSuppliers()
  formDialog.value.openEdit(po.value)
}

function handleSaved(saved) {
  po.value = saved
  notify.success('採購單已更新')
}

const statusNotice = computed(() => {
  switch (po.value?.status) {
    case 'DRAFT':
      return '這是草稿；送審前要填好預計到貨日和每一行的單價。'
    case 'PENDING_APPROVAL':
      return '等待採購主管核准；核准後才產生正式 PDF，算是向供應商下單。'
    case 'APPROVED':
      return '已下單，等待供應商到貨；到貨後由倉管驗收入庫。'
    case 'PARTIALLY_RECEIVED':
      return '部分到貨；剩下的不再等時，可以短收結案。'
    case 'CLOSED':
      return po.value.shortClose ? '已短收結案，沒到的數量不再等。' : '已全部到貨結案。'
    case 'CANCELLED':
      return po.value.cancellation ? '已取消，正式 PDF 已作廢。' : '草稿已放棄，不能再修改或送審。'
    default:
      return ''
  }
})

// 取消或短收結案的紀錄：原因、操作人、時間
const closure = computed(() => {
  if (po.value?.cancellation) return { label: '取消原因', ...po.value.cancellation }
  if (po.value?.shortClose) return { label: '短收結案原因', ...po.value.shortClose }
  return null
})

// 對話框與命令
const openDialog = ref('') // cancelDraft、cancel、closeShort
const isSubmitting = ref(false)
const commandError = shallowRef(null)

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    po.value = await command()
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => po.value.version

function open(key) {
  commandError.value = null
  openDialog.value = key
}

async function handleSubmit() {
  await run(
    () => submitPurchaseOrder(poId.value, { version: version() }),
    `${po.value.poNumber} 已送審，等待採購主管核准`,
  )
  if (commandError.value) notify.error(commandError.value.message)
}

function confirmCancelDraft() {
  run(() => cancelPurchaseOrderDraft(poId.value, { version: version() }), '草稿已放棄')
}

function confirmCancel(reason) {
  run(
    () => cancelPurchaseOrder(poId.value, { reason, version: version() }),
    `${po.value.poNumber} 已取消`,
  )
}

function confirmCloseShort(reason) {
  run(
    () => closePurchaseOrderShort(poId.value, { reason, version: version() }),
    `${po.value.poNumber} 已短收結案`,
  )
}

// 正式 PDF：後端直接回傳檔案，用瀏覽器下載
const isDownloading = ref(false)

async function downloadDocument() {
  isDownloading.value = true
  try {
    // 檔名同後端：PO 編號，已作廢的加 -voided
    const voided = po.value.status === 'CANCELLED' ? '-voided' : ''
    const { blob, filename } = await downloadPurchaseOrderDocument(
      poId.value,
      `${po.value.poNumber}${voided}.pdf`,
    )
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = filename
    link.click()
    URL.revokeObjectURL(url)
  } catch (e) {
    notify.error(e.message)
  } finally {
    isDownloading.value = false
  }
}

const qty = (value) => (value === null || value === undefined ? '—' : formatFactor(value))
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="po">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'purchaseOrders' }">採購管理</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ po.poNumber }}</span>
        </nav>
        <h1>
          <span class="mono">{{ po.poNumber }}</span>
          <StatusTag map="po" :code="po.status" />
          <button
            v-if="actions.document"
            type="button"
            class="btn"
            :disabled="isDownloading"
            @click="downloadDocument"
          >
            <span class="lead">
              <AppIcon name="doc" :size="15" />{{
                po.status === 'CANCELLED' ? '下載正式 PDF（已作廢）' : '下載正式 PDF'
              }}
            </span>
          </button>
        </h1>
        <!-- 狀態提示用一行彩色字；退回意見目前沒有提供給建立者的 API，先請使用者洽核准主管 -->
        <p v-if="po.status === 'RETURNED'" class="notice danger" role="alert">
          <AppIcon
            name="ret"
            :size="15"
          />主管已退回，請修改後重新送審。退回原因請洽核准的採購主管。
        </p>
        <p v-else-if="statusNotice" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
          <RouterLink
            v-if="approvalId"
            :to="{ name: 'approvalDetail', params: { id: approvalId } }"
            class="notice-link"
          >
            前往核准 →
          </RouterLink>
        </p>
        <p v-if="closure" class="closure">
          {{ closure.label }}：{{ closure.reason }}
          <span class="sub">{{ closure.by?.name ?? '—' }}・{{ formatDateTime(closure.at) }}</span>
        </p>
      </header>

      <!-- 進度條：建立 → 送審 → 核准下單 → 結案，時間放在每一步下面 -->
      <ol class="card steps" aria-label="採購單進度">
        <li
          v-for="(s, i) in steps"
          :key="s.key"
          class="step"
          :class="s.state"
          :aria-current="s.state === 'current' ? 'step' : undefined"
        >
          <span class="dot" aria-hidden="true">
            <template v-if="s.state === 'done'">✓</template>
            <template v-else-if="s.state === 'bad'">!</template>
            <template v-else-if="s.state !== 'off'">{{ i + 1 }}</template>
          </span>
          <span class="step-name">{{ s.label }}</span>
          <span v-if="s.time" class="step-time mono">{{ formatDateTime(s.time) }}</span>
          <span v-else-if="s.note" class="step-time">{{ s.note }}</span>
        </li>
      </ol>

      <!-- 採購單內容：基本資料與明細排成同一張單 -->
      <section class="card sheet-card" aria-labelledby="sheet-title">
        <div class="info-head">
          <h2 id="sheet-title" class="section-title">採購單內容</h2>
          <div class="actions">
            <button
              v-if="actions.cancelDraft"
              type="button"
              class="btn-quiet"
              @click="open('cancelDraft')"
            >
              <AppIcon name="trash" :size="15" />放棄草稿
            </button>
            <button v-if="actions.edit" type="button" class="btn" @click="openEdit">
              <span class="lead"><AppIcon name="edit" :size="15" />編輯</span>
            </button>
            <button
              v-if="actions.submit"
              type="button"
              class="btn btn-primary"
              :disabled="isSubmitting"
              @click="handleSubmit"
            >
              <span class="lead">
                <AppIcon name="send" :size="15" />{{
                  po.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <table class="sheet head-sheet">
          <caption class="sr-only">
            採購單基本資料
          </caption>
          <colgroup>
            <col class="key" />
            <col />
            <col class="key" />
            <col />
          </colgroup>
          <tbody>
            <tr>
              <th scope="row">供應商</th>
              <td>
                {{ po.supplier?.name ?? '—' }}
                <span class="mono sub">{{ po.supplier?.supplierCode }}</span>
              </td>
              <th scope="row">預計到貨日</th>
              <td class="mono">
                {{ po.expectedArrivalDate ? formatDate(po.expectedArrivalDate) : '—' }}
              </td>
            </tr>
            <tr>
              <th scope="row">建立人</th>
              <td>{{ po.createdBy?.name ?? '—' }}</td>
              <th scope="row">備註</th>
              <td>{{ po.remark || '—' }}</td>
            </tr>
          </tbody>
        </table>

        <p class="head-note">
          {{ isDraftLike ? '草稿的金額是試算，送審時才保存' : '金額為送審時保存的未稅金額' }}
        </p>
        <div class="sheet-wrap">
          <table class="sheet">
            <caption class="sr-only">
              採購單明細
            </caption>
            <thead>
              <tr>
                <th scope="col" class="no">#</th>
                <th scope="col">商品</th>
                <th scope="col">用途</th>
                <th scope="col" class="num">數量</th>
                <th scope="col" class="num">基準數量</th>
                <th scope="col" class="num">未稅單價</th>
                <th scope="col" class="num">未稅金額</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in po.lines" :key="l.id">
                <td class="no mono">{{ l.lineNo }}</td>
                <td>
                  {{ l.itemName }}
                  <span class="mono sub">{{ l.itemCode }}</span>
                </td>
                <td>
                  <template v-if="l.source">
                    <RouterLink
                      v-if="canViewOrders"
                      :to="{ name: 'salesOrderDetail', params: { id: l.source.salesOrderId } }"
                      class="doc-link mono"
                    >
                      {{ l.source.salesOrderNumber }}
                    </RouterLink>
                    <span v-else class="mono">{{ l.source.salesOrderNumber }}</span>
                    <span class="sub">第 {{ l.source.salesOrderLineNo }} 行</span>
                  </template>
                  <template v-else>一般補庫</template>
                </td>
                <td class="num">
                  <span class="mono">{{ qty(l.quantity) }}</span> {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num">
                  <span class="mono">{{ qty(l.baseQty) }}</span>
                  {{ unitLabel(units, l.baseUnit) }}
                </td>
                <td class="num mono">
                  <span v-if="l.unitPriceExcludingTax == null" class="missing">未填</span>
                  <template v-else>{{ formatMoney(l.unitPriceExcludingTax) }}</template>
                </td>
                <td class="num mono">
                  {{
                    l.lineAmountExcludingTax == null ? '—' : formatMoney(l.lineAmountExcludingTax)
                  }}
                </td>
              </tr>
              <tr v-if="!po.lines.length">
                <td colspan="7" class="state">還沒有明細</td>
              </tr>
            </tbody>
            <tfoot>
              <tr class="grand">
                <th scope="row" colspan="6">未稅合計</th>
                <td class="num mono">
                  {{ po.untaxedAmount == null ? '—' : formatMoney(po.untaxedAmount) }}
                </td>
              </tr>
            </tfoot>
          </table>
        </div>
      </section>

      <!-- 收貨進度與收貨紀錄：核准後才有，數量皆為庫存基準單位，只有合格數量算收貨 -->
      <section v-if="po.approvedAt" class="card" aria-labelledby="receive-title">
        <div class="card-head">
          <h3 id="receive-title"><AppIcon name="inbound" />收貨進度</h3>
          <div class="head-tools">
            <button v-if="actions.cancel" type="button" class="btn" @click="open('cancel')">
              <span class="lead"><AppIcon name="trash" :size="15" />取消 PO</span>
            </button>
            <button v-if="actions.closeShort" type="button" class="btn" @click="open('closeShort')">
              <span class="lead"><AppIcon name="check" :size="15" />短收結案</span>
            </button>
          </div>
        </div>
        <div class="table-wrap">
          <table class="table receive-table">
            <caption class="sr-only">
              每筆明細的收貨進度
            </caption>
            <thead>
              <tr>
                <th scope="col">#</th>
                <th scope="col">商品</th>
                <th scope="col" class="num">訂購</th>
                <th scope="col" class="num">已收（合格）</th>
                <th scope="col" class="num">已取消</th>
                <th scope="col" class="num">未到貨</th>
                <th scope="col">明細狀態</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in po.lines" :key="l.id">
                <td class="mono">{{ l.lineNo }}</td>
                <td class="mono">{{ l.itemCode }}</td>
                <td class="num mono">{{ qty(l.baseQty) }}</td>
                <td class="num mono">{{ qty(l.acceptedBaseQty) }}</td>
                <td class="num mono">{{ qty(l.cancelledBaseQty) }}</td>
                <td class="num mono">{{ qty(l.openBaseQty) }}</td>
                <td><StatusTag map="poLine" :code="l.status" /></td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="receive-note">數量為庫存基準單位，只有合格數量算收貨</p>

        <h4 class="receipt-title"><AppIcon name="list" :size="16" />收貨紀錄</h4>
        <div class="table-wrap">
          <table class="table">
            <caption class="sr-only">
              這張採購單的收貨紀錄
            </caption>
            <thead>
              <tr>
                <th scope="col">收貨編號</th>
                <th scope="col">到貨日</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in po.receipts" :key="r.id">
                <td>
                  <RouterLink
                    v-if="canViewReceipts"
                    :to="{ name: 'goodsReceiptDetail', params: { id: r.id } }"
                    class="doc-link mono"
                  >
                    {{ r.receiptNumber }}
                  </RouterLink>
                  <span v-else class="mono">{{ r.receiptNumber }}</span>
                </td>
                <td class="mono">{{ formatDate(r.receivedDate) }}</td>
              </tr>
              <tr v-if="!po.receipts.length">
                <td colspan="2" class="state">還沒有收貨紀錄</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
  </div>

  <PurchaseOrderFormDialog
    ref="formDialog"
    :suppliers="supplierPage?.content ?? []"
    :units="units ?? []"
    @saved="handleSaved"
  />
  <ConfirmDialog
    :open="openDialog === 'cancelDraft'"
    title="放棄草稿"
    :description="`放棄後「${po?.poNumber ?? ''}」會變成已取消，不能再修改或送審；關聯訂單的數量會回到尚待規劃。`"
    confirm-label="確認放棄"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancelDraft' : ''"
    @confirm="confirmCancelDraft"
  />
  <ReasonDialog
    :open="openDialog === 'cancel'"
    :title="`取消 ${po?.poNumber ?? ''}`"
    description="取消後這張採購單不再等供應商出貨，正式 PDF 會作廢。只有還沒收過貨的採購單可以取消。"
    confirm-label="確認取消"
    placeholder="請說明為什麼要取消，例如供應商無法供貨"
    danger
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancel' : ''"
    @confirm="confirmCancel"
  />
  <ReasonDialog
    :open="openDialog === 'closeShort'"
    :title="`短收結案 ${po?.poNumber ?? ''}`"
    description="結案後還沒到的數量不再等，這張採購單變成已結案。已收的貨不受影響。"
    confirm-label="確認結案"
    placeholder="請說明為什麼不再等，例如供應商停產"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'closeShort' : ''"
    @confirm="confirmCloseShort"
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

.page-head h1 .btn {
  font-size: 13px;
  font-weight: 600;
}

.notice {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--accent);
}

.notice.danger {
  color: var(--danger);
}

.notice .icon {
  flex: none;
}

.notice-link {
  margin-left: 8px;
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

.actions .btn {
  min-width: 0;
  justify-content: center;
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

/* 進度條：圓點之間用線連起來，走過的線是綠色 */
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

.step.bad::before {
  background: var(--danger);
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

.step.bad .dot {
  border-color: var(--danger);
  background: var(--danger);
  color: #fff;
}

.step.off .dot {
  border-style: dashed;
}

.step-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.step.current .step-name {
  color: var(--accent);
}

.step.bad .step-name {
  color: var(--danger);
}

.step.off .step-name {
  color: var(--ink-3);
}

.step-time {
  font-size: 12px;
  color: var(--ink-3);
}

/* 採購單內容：格線表格，基本資料與明細同一張單 */
.sheet-card {
  padding: 20px 24px 22px;
}

.sheet-card .info-head {
  margin-bottom: 16px;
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

.sheet .grand td {
  font-size: 17px;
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

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}

.table th:last-child,
.table td:last-child {
  padding-right: 20px;
}

.num {
  text-align: right;
}

.missing {
  font-size: 12px;
  font-weight: 600;
  color: var(--danger);
}

/* 收貨進度的欄與欄之間用灰線分開，同銷售訂單的供應狀態 */
.receive-table th + th,
.receive-table td + td {
  border-left: 1px solid var(--line-soft);
}

.receive-note {
  margin: 0;
  padding: 8px 20px 12px;
  font-size: 12.5px;
  text-align: right;
  color: var(--ink-3);
}

.head-tools {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 8px 14px;
}

.head-tools .btn {
  min-width: 0;
  justify-content: center;
}

.receipt-title {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 16px 8px;
  border-top: 1px solid var(--line-soft);
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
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
