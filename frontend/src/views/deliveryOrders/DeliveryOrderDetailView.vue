<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  downloadDeliveryOrderDocument,
  fetchDeliveryOrder,
  voidDeliveryOrder,
  withdrawDeliveryOrder,
} from '@/api/deliveryOrders'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import DeliveryOrderPostDialog from '@/components/deliveryOrders/DeliveryOrderPostDialog.vue'
import DeliveryOrderReadyDialog from '@/components/deliveryOrders/DeliveryOrderReadyDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { deliveryOrderActions, deliveryOrderSteps } from '@/config/deliveryOrders'
import { DELIVERY_METHOD_LABELS } from '@/config/salesOrders'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime } from '@/utils/format'
import { notify } from '@/utils/notify'

// 出貨單詳情（WH-03）：進度條、出貨內容（交貨資料與明細同一張單）。版面同採購單詳情。
// 只顯示履約需要的資料，不含價格（12 號 §8.1）。倉管看不到銷售單，SO 編號只有能看銷售單的人可以點。
// 撤回、作廢會跳確認；過帳不能作廢，對話框本身就是確認；完成揀貨可以作廢重來，不另外確認。
const route = useRoute()
const authStore = useAuthStore()
const deliveryOrderId = computed(() => Number(route.params.id))
const canViewOrders = authStore.hasPermission('SO_VIEW')

const {
  data: deliveryOrder,
  isLoading,
  error,
  reload,
} = useAsync(() => fetchDeliveryOrder(deliveryOrderId.value))
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => deliveryOrderActions(deliveryOrder.value, authStore))
const steps = computed(() => (deliveryOrder.value ? deliveryOrderSteps(deliveryOrder.value) : []))
const isShipped = computed(() => !!deliveryOrder.value?.ready)

const statusNotice = computed(() => {
  switch (deliveryOrder.value?.status) {
    case 'DRAFT':
      return '業務已通知出貨，等待倉管揀貨並回報實際數量。'
    case 'READY':
      return '已完成揀貨，三聯出貨單已產生；貨物交付司機時請執行出貨過帳。'
    case 'POSTED':
      return '已出貨過帳，庫存已扣減並產生應收帳款。'
    default:
      return ''
  }
})

// 對話框與命令
const readyDialog = ref(null)
const postDialog = ref(null)
const openDialog = ref('') // withdraw、void
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(key) {
  commandError.value = null
  openDialog.value = key
}

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    deliveryOrder.value = await command()
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => deliveryOrder.value.version

function confirmWithdraw() {
  run(
    () => withdrawDeliveryOrder(deliveryOrderId.value, { version: version() }),
    `${deliveryOrder.value.doNumber} 已撤回`,
  )
}

function confirmVoid(reason) {
  run(
    () => voidDeliveryOrder(deliveryOrderId.value, { reason, version: version() }),
    `${deliveryOrder.value.doNumber} 已作廢`,
  )
}

function handleReady(saved) {
  deliveryOrder.value = saved
  notify.success(`${saved.doNumber} 已完成揀貨，出貨單已產生`)
}

function handlePosted(saved) {
  deliveryOrder.value = saved
  notify.success(`${saved.doNumber} 已出貨過帳`)
}

// 出貨單 PDF：後端直接回傳檔案，用瀏覽器下載
const isDownloading = ref(false)

async function downloadDocument() {
  isDownloading.value = true
  try {
    // 檔名同後端：DO 編號，已作廢的加 -voided
    const voided = deliveryOrder.value.status === 'VOIDED' ? '-voided' : ''
    const { blob, filename } = await downloadDeliveryOrderDocument(
      deliveryOrderId.value,
      `${deliveryOrder.value.doNumber}${voided}.pdf`,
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

    <template v-else-if="deliveryOrder">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'deliveryOrders' }">出貨單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ deliveryOrder.doNumber }}</span>
        </nav>
        <div class="title-row">
          <h1>
            <span class="mono">{{ deliveryOrder.doNumber }}</span>
            <StatusTag map="do" :code="deliveryOrder.status" />
          </h1>
          <!-- 匯出 PDF 的按鈕統一放在標題區的右下角，貼近下面的進度條 -->
          <button
            v-if="actions.document"
            type="button"
            class="btn"
            :disabled="isDownloading"
            @click="downloadDocument"
          >
            <span class="lead">
              <AppIcon name="download" :size="15" />{{
                deliveryOrder.status === 'VOIDED' ? '匯出出貨單（已作廢）' : '匯出出貨單'
              }}
            </span>
          </button>
        </div>
        <p v-if="statusNotice" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
        <p v-if="deliveryOrder.voidance" class="closure">
          作廢原因：{{ deliveryOrder.voidance.reason }}
          <span class="sub"
            >{{ deliveryOrder.voidance.by?.name ?? '—' }}・{{
              formatDateTime(deliveryOrder.voidance.at)
            }}</span
          >
        </p>
      </header>

      <!-- 進度條：通知出貨 → 完成揀貨 → 出貨過帳，時間與操作人放在每一步下面 -->
      <ol class="card steps" aria-label="出貨單進度">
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

      <!-- 出貨內容：交貨資料與明細排成同一張單，不含價格 -->
      <section class="card sheet-card" aria-labelledby="sheet-title">
        <div class="info-head">
          <h2 id="sheet-title" class="section-title">出貨內容</h2>
          <div class="actions">
            <button
              v-if="actions.withdraw"
              type="button"
              class="btn-quiet"
              @click="open('withdraw')"
            >
              <AppIcon name="ret" :size="15" />撤回通知
            </button>
            <button v-if="actions.void" type="button" class="btn-quiet" @click="open('void')">
              <AppIcon name="trash" :size="15" />作廢
            </button>
            <button
              v-if="actions.ready"
              type="button"
              class="btn btn-primary"
              @click="readyDialog.open(deliveryOrder)"
            >
              <span class="lead"><AppIcon name="check" :size="15" />完成揀貨</span>
            </button>
            <button
              v-if="actions.post"
              type="button"
              class="btn btn-primary"
              @click="postDialog.open(deliveryOrder)"
            >
              <span class="lead"><AppIcon name="truck" :size="15" />出貨過帳</span>
            </button>
          </div>
        </div>

        <table class="sheet head-sheet">
          <caption class="sr-only">
            出貨單基本資料
          </caption>
          <colgroup>
            <col class="key" />
            <col />
            <col class="key" />
            <col />
          </colgroup>
          <tbody>
            <tr>
              <th scope="row">銷售訂單</th>
              <td>
                <RouterLink
                  v-if="canViewOrders"
                  :to="{ name: 'salesOrderDetail', params: { id: deliveryOrder.salesOrder.id } }"
                  class="doc-link mono"
                >
                  {{ deliveryOrder.salesOrder.soNumber }}
                </RouterLink>
                <span v-else class="mono">{{ deliveryOrder.salesOrder.soNumber }}</span>
              </td>
              <th scope="row">客戶單號</th>
              <td class="mono">{{ deliveryOrder.salesOrder.customerOrderNumber || '—' }}</td>
            </tr>
            <tr>
              <th scope="row">客戶</th>
              <td>
                {{ deliveryOrder.customer?.name ?? '—' }}
                <span class="mono sub">{{ deliveryOrder.customer?.customerCode }}</span>
              </td>
              <th scope="row">交貨方式</th>
              <td>
                {{
                  DELIVERY_METHOD_LABELS[deliveryOrder.delivery?.method] ??
                  deliveryOrder.delivery?.method ??
                  '—'
                }}
              </td>
            </tr>
            <tr>
              <th scope="row">交貨地址</th>
              <td>{{ deliveryOrder.delivery?.address || '—' }}</td>
              <th scope="row">聯絡人</th>
              <td>
                {{ deliveryOrder.delivery?.contactName || '—' }}
                <span v-if="deliveryOrder.delivery?.contactPhone" class="mono sub">{{
                  deliveryOrder.delivery.contactPhone
                }}</span>
              </td>
            </tr>
            <tr>
              <th scope="row">預計出貨日</th>
              <td class="mono">{{ formatDate(deliveryOrder.plannedShipmentDate) }}</td>
              <th scope="row">實際出貨日</th>
              <td class="mono">{{ formatDate(deliveryOrder.actualShipmentDate) }}</td>
            </tr>
            <tr>
              <th scope="row">通知人</th>
              <td>{{ deliveryOrder.createdBy?.name ?? '—' }}</td>
              <th scope="row">備註</th>
              <td>{{ deliveryOrder.remark || '—' }}</td>
            </tr>
            <tr v-if="deliveryOrder.ready || deliveryOrder.posted">
              <th scope="row">揀貨</th>
              <td>
                {{ deliveryOrder.ready?.by?.name ?? '—' }}
                <span v-if="deliveryOrder.ready" class="mono sub">{{
                  formatDateTime(deliveryOrder.ready.at)
                }}</span>
              </td>
              <th scope="row">過帳</th>
              <td>
                {{ deliveryOrder.posted?.by?.name ?? '—' }}
                <span v-if="deliveryOrder.posted" class="mono sub">{{
                  formatDateTime(deliveryOrder.posted.at)
                }}</span>
              </td>
            </tr>
          </tbody>
        </table>

        <p class="head-note">數量以銷售訂單單位顯示；實際出貨數量於揀貨完成後顯示</p>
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
                <th scope="col" class="num">預計出貨</th>
                <th scope="col" class="num">實際出貨</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in deliveryOrder.lines" :key="l.id">
                <td class="no mono">{{ l.lineNo }}</td>
                <td>
                  {{ l.itemName }}
                  <span class="mono sub">{{ l.itemCode }}</span>
                </td>
                <td class="mono">{{ l.customerItemCode }}</td>
                <td class="num">
                  <span class="mono">{{ qty(l.plannedQuantity) }}</span>
                  {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num">
                  <template v-if="isShipped">
                    <span class="mono">{{ qty(l.actualQuantity) }}</span>
                    {{ unitLabel(units, l.unit) }}
                  </template>
                  <template v-else>—</template>
                </td>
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

  <DeliveryOrderReadyDialog ref="readyDialog" :units="units ?? []" @saved="handleReady" />
  <DeliveryOrderPostDialog ref="postDialog" @saved="handlePosted" />
  <ConfirmDialog
    :open="openDialog === 'withdraw'"
    title="撤回通知"
    :description="`撤回後「${deliveryOrder?.doNumber ?? ''}」將作廢，數量回到銷售訂單的預留，可重新通知出貨。`"
    confirm-label="確認撤回"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'withdraw' : ''"
    @confirm="confirmWithdraw"
  />
  <ReasonDialog
    :open="openDialog === 'void'"
    :title="`作廢 ${deliveryOrder?.doNumber ?? ''}`"
    :description="
      deliveryOrder?.status === 'READY'
        ? '作廢後此出貨單將不會出貨，三聯出貨單 PDF 一併作廢；數量回到銷售訂單的預留。'
        : '作廢後此出貨單將不會出貨，數量回到銷售訂單的預留。'
    "
    confirm-label="確認作廢"
    placeholder="請說明作廢原因，例如：客戶改期"
    danger
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'void' : ''"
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

/* 匯出 PDF 的按鈕放在標題區的右下角：靠最右邊、貼近下面的進度條卡片（和它只隔一個卡片間距） */
.page-head {
  position: relative;
}

.title-row {
  margin-top: 8px;
}

.page-head .title-row h1 {
  margin-top: 0;
}

.title-row .btn {
  position: absolute;
  right: 0;
  bottom: 0;
  font-size: 13px;
  font-weight: 600;
}

/* 窄螢幕：按鈕回到標題下面，不疊在文字上 */
@media (max-width: 900px) {
  .title-row .btn {
    position: static;
    margin-top: 8px;
  }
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

.actions .btn {
  min-width: 0;
  justify-content: center;
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

/* 進度條：圓點之間用線連起來，走過的線是綠色（同採購單） */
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

/* 出貨內容：格線表格，同採購單內容 */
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
