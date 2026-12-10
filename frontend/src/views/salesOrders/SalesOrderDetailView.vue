<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { fetchApprovalHistory } from '@/api/approvals'
import { fetchCustomers } from '@/api/customers'
import { fetchDeliveryOrders } from '@/api/deliveryOrders'
import { fetchSalesOrderCancellations } from '@/api/salesOrderCancellations'
import {
  cancelSalesOrder,
  downloadSalesOrderConfirmation,
  fetchSalesOrder,
  submitSalesOrder,
} from '@/api/salesOrders'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import ApprovalHistorySection from '@/components/approvals/ApprovalHistorySection.vue'
import ApprovalReturnNotice from '@/components/approvals/ApprovalReturnNotice.vue'
import ApprovalReviewCard from '@/components/approvals/ApprovalReviewCard.vue'
import DeliveryOrderNotifyDialog from '@/components/deliveryOrders/DeliveryOrderNotifyDialog.vue'
import PurchaseOrderTransferDialog from '@/components/purchaseOrders/PurchaseOrderTransferDialog.vue'
import SalesOrderCancellationDialog from '@/components/salesOrders/SalesOrderCancellationDialog.vue'
import SalesOrderFormDialog from '@/components/salesOrders/SalesOrderFormDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { paymentTermLabel } from '@/config/customers'
import {
  DELIVERY_METHOD_LABELS,
  SUPPLY_COLUMNS,
  salesOrderActions,
  cancelledRows,
  salesOrderSteps,
} from '@/config/salesOrders'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime, formatMoney } from '@/utils/format'
import { notify } from '@/utils/notify'

// 銷售訂單詳情（SAL-02）：進度條、訂單內容（基本資料與明細同一張單）、供應狀態、餘量取消、關聯單據。
// 依 12 號文件 §6.1 的區塊排列；關聯單據只放出貨單（採購單與來源紀錄後端還沒提供依訂單查詢）。
// 核准與退回走核准作業；待核准時給有權核准的人一個「前往核准」連結。
const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const orderId = computed(() => Number(route.params.id))

const { data: order, isLoading, error, reload } = useAsync(() => fetchSalesOrder(orderId.value))
const historySection = ref(null)
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => salesOrderActions(order.value, authStore))

// 訂單確認單：後端直接回傳 PDF，用瀏覽器下載。
// 讀不到後端檔名時用「SO 編號-confirmation.pdf」；版次由後端決定，前端不自己算
const isDownloading = ref(false)
async function downloadConfirmation() {
  isDownloading.value = true
  try {
    const { blob, filename } = await downloadSalesOrderConfirmation(
      orderId.value,
      `${order.value.soNumber}-confirmation.pdf`,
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
const isDraftLike = computed(() => ['DRAFT', 'RETURNED'].includes(order.value?.status))
const hasSupply = computed(() => order.value?.lines.some((l) => l.supply))
const isPickup = computed(() => order.value?.deliveryMethod === 'CUSTOMER_PICKUP')
// 已退回時，進度條的「已退回」顯示最近一次退回的時間（核准紀錄裡的退回動作）
const returnedAt = ref(null)
watch(
  () => (order.value?.status === 'RETURNED' ? order.value.id : null),
  async (id) => {
    returnedAt.value = null
    if (!id) return
    try {
      const history = await fetchApprovalHistory('SALES_ORDER', id)
      const returns = (history.entries ?? []).filter((e) => e.actionType === 'RETURN')
      returnedAt.value = returns.at(-1)?.createdAt ?? null
    } catch {
      // 查不到核准紀錄時只是不顯示時間，退回原因由上方的提示另外查
    }
  },
  { immediate: true },
)
const steps = computed(() =>
  order.value ? salesOrderSteps(order.value, { returnedAt: returnedAt.value }) : [],
)

// 餘量取消：核准後才可能有
const { data: cancellations, reload: loadCancellations } = useAsync(
  () => fetchSalesOrderCancellations(orderId.value),
  { immediate: false },
)
// 已核准的訂單就能申請；待核准中不能再申請。已退回的那筆只留紀錄，可以重新申請
const canRequestCancellation = computed(
  () =>
    actions.value.requestCancellation &&
    cancellations.value &&
    !cancellations.value.some((c) => c.status === 'PENDING_APPROVAL'),
)
// 已核准的取消用紅字列在明細下面，合計改成後端的有效金額（扣掉已核准取消，送審後才有值）
const cancelled = computed(() =>
  order.value ? cancelledRows(order.value, cancellations.value) : [],
)
const hasEffectiveAmounts = computed(
  () => cancelled.value.length > 0 && order.value.effectiveUntaxedAmount != null,
)

// 餘量取消紀錄：每筆申請可以展開看取消了哪幾行。數量照後端回傳的訂購單位與基準數量顯示，
// 基準單位取自訂單明細（取消明細只有基準數量，沒有單位）。
const cancellationRecords = computed(() => {
  const orderLines = new Map((order.value?.lines ?? []).map((line) => [line.id, line]))
  return (cancellations.value ?? []).map((record) => ({
    ...record,
    lines: (record.lines ?? []).map((line) => ({
      ...line,
      baseUnit: orderLines.get(line.salesOrderLineId)?.baseUnit,
    })),
  }))
})
// 「預計交期」抽屜：列出每一行的交期（後端回傳的 deliveryDate；行自己有填就是自己的，沒填沿用表頭）
const isDeliveryDatesOpen = ref(false)

const expandedCancellations = ref([]) // 展開中的申請 id
const isCancellationOpen = (id) => expandedCancellations.value.includes(id)
function toggleCancellation(id) {
  expandedCancellations.value = isCancellationOpen(id)
    ? expandedCancellations.value.filter((value) => value !== id)
    : [...expandedCancellations.value, id]
}
watch(orderId, () => {
  expandedCancellations.value = []
})

// 待核准的餘量取消：主管在這頁直接核准或退回
const pendingCancellations = computed(() =>
  (cancellations.value ?? []).filter((c) => c.status === 'PENDING_APPROVAL'),
)

// 餘量取消核准或退回後，明細的取消列、合計和取消清單都要更新
function handleCancellationDecided() {
  reload()
  loadCancellations()
}

// 關聯單據：這張訂單的出貨單（GET /delivery-orders?salesOrderId=，D-075），依出貨單編號由小到大，
// 也就是通知先後。要同時能看出貨單才查（採購看得到訂單、看不到出貨單）
const canViewDeliveries = authStore.hasPermission('DO_VIEW')
const { data: deliveryPage, reload: loadDeliveries } = useAsync(
  () =>
    fetchDeliveryOrders({ salesOrderId: orderId.value, page: 0, size: 100, sort: 'doNumber,asc' }),
  { immediate: false },
)

watch(
  () => order.value?.status,
  (status) => {
    if (['APPROVED', 'CLOSED'].includes(status)) loadCancellations()
    if (['APPROVED', 'CLOSED'].includes(status) && canViewDeliveries) loadDeliveries()
  },
)

// 編輯對話框的選項（已啟用的客戶），按［編輯］時才取
const { data: customerPage, reload: loadCustomers } = useAsync(
  () => fetchCustomers({ status: 'ACTIVE', page: 0, size: 100 }),
  { immediate: false },
)

const formDialog = ref(null)

function openEdit() {
  loadCustomers()
  formDialog.value.openEdit(order.value)
}

const statusNotice = computed(() => {
  switch (order.value?.status) {
    case 'DRAFT':
      return '此為草稿，確認資料後請送審。'
    case 'PENDING_APPROVAL':
      return '等待業務主管核准；核准後將預留庫存。'
    case 'APPROVED':
      return '已核准並依可用量預留庫存；開始出貨後，未出貨的部分可申請餘量取消。'
    case 'CLOSED':
      return '已結案：所有明細均已出貨或取消。'
    case 'CANCELLED':
      return '已放棄，無法再修改或送審。'
    default:
      return ''
  }
})

// 對話框與命令
const openDialog = ref('') // cancel
const isSubmitting = ref(false)
const commandError = shallowRef(null)

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    order.value = await command()
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => order.value.version

const cancellationDialog = ref(null)

// 每次申請都抓最新的訂單與申請清單，數量才會是目前的剩餘量
async function openCancellation() {
  try {
    order.value = await fetchSalesOrder(orderId.value)
    await loadCancellations()
    cancellationDialog.value.open()
  } catch (e) {
    notify.error(e.message)
  }
}

function handleCancellationSaved(saved, { submitFailure }) {
  const number = saved.cancellationNumber
  if (submitFailure) {
    notify.error(`${number} 送審失敗：${submitFailure.message}。請重新申請。`)
  } else {
    notify.success(`${number} 已送審，等待業務主管核准`)
  }
  loadCancellations()
}

// 通知出貨：先抓最新的訂單，供應數字才是目前的；成功後更新供應狀態與關聯單據
const notifyDialog = ref(null)

async function openNotify() {
  try {
    order.value = await fetchSalesOrder(orderId.value)
    notifyDialog.value.open()
  } catch (e) {
    notify.error(e.message)
  }
}

async function handleNotified(saved) {
  notify.success(`已通知出貨 ${saved.doNumber}`)
  try {
    order.value = await fetchSalesOrder(orderId.value)
  } catch (e) {
    notify.error(e.message)
  }
  loadDeliveries()
}

// 轉採購單：存成草稿後到採購單補資料、送審
const transferDialog = ref(null)

function handleTransferred(saved, { added }) {
  notify.success(added ? `已加入 ${saved.poNumber}` : `已建立 ${saved.poNumber} 草稿`)
  router.push({ name: 'purchaseOrderDetail', params: { id: saved.id } })
}

async function handleSubmit() {
  await run(
    () => submitSalesOrder(orderId.value, { version: version() }),
    `${order.value.soNumber} 已送審，等待業務主管核准`,
  )
  if (commandError.value) notify.error(commandError.value.message)
  else historySection.value?.reload()
}

// 核准或退回後：重新載入資料與核准紀錄
function handleDecided() {
  reload()
  historySection.value?.reload()
}

function openCancel() {
  commandError.value = null
  openDialog.value = 'cancel'
}

function confirmCancel() {
  run(() => cancelSalesOrder(orderId.value, { version: version() }), '草稿已放棄')
}

function handleSaved(saved) {
  order.value = saved
  notify.success('訂單已更新')
}

const qty = (value) => (value === null || value === undefined ? '—' : formatFactor(value))
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="order">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'salesOrders' }">銷售管理</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ order.soNumber }}</span>
        </nav>
        <div class="title-row">
          <h1>
            <span class="mono">{{ order.soNumber }}</span>
            <StatusTag map="so" :code="order.status" />
          </h1>
          <!-- 匯出 PDF 的按鈕統一放在標題區的右下角，貼近下面的進度條 -->
          <button
            v-if="actions.confirmation"
            type="button"
            class="btn"
            :disabled="isDownloading"
            @click="downloadConfirmation"
          >
            <span class="lead"><AppIcon name="download" :size="15" />匯出訂單確認單</span>
          </button>
        </div>
        <!-- 狀態提示用一行彩色字，不用底色框；退回時附上核准紀錄裡最新的退回原因 -->
        <ApprovalReturnNotice
          v-if="order.status === 'RETURNED'"
          target-type="SALES_ORDER"
          :target-id="order.id"
        />
        <!-- 主管看得到下面的待核准卡片，就不再顯示「等待核准」提示 -->
        <p v-else-if="statusNotice && !actions.approve" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
      </header>

      <!-- 待核准：訂單本身，以及待核准的餘量取消（一筆一張卡片，列出要取消的明細） -->
      <ApprovalReviewCard
        v-if="actions.approve"
        target-type="SALES_ORDER"
        :target-id="order.id"
        :target-label="order.soNumber"
        @decided="handleDecided"
      />
      <template v-if="actions.reviewCancellation">
        <ApprovalReviewCard
          v-for="c in pendingCancellations"
          :key="c.id"
          target-type="SO_CANCELLATION"
          :target-id="c.id"
          :target-label="c.cancellationNumber"
          @decided="handleCancellationDecided"
        >
          <span class="mono">{{ c.cancellationNumber }}</span
          >・{{ c.reason }}
          <ul class="cancel-lines">
            <li v-for="l in c.lines" :key="l.id">
              <span class="mono">#{{ l.lineNo }} {{ l.customerItemCode }}</span> 取消
              <b class="mono">{{ qty(l.quantity) }}</b> {{ unitLabel(units, l.unit) }}
            </li>
          </ul>
        </ApprovalReviewCard>
      </template>

      <!-- 草稿與退回：後端列出送審前要處理的問題，例如缺少價格 -->
      <ul v-if="isDraftLike && order.warnings?.length" class="warnings" role="alert">
        <li v-for="w in order.warnings" :key="w"><AppIcon name="alert" :size="15" />{{ w }}</li>
      </ul>

      <!-- 進度條：建立 → 送審 → 核准 → 結案，時間放在每一步下面 -->
      <ol class="card steps" aria-label="訂單進度">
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

      <!-- 訂單內容：基本資料與明細排成同一張單，像紙本訂單 -->
      <section class="card sheet-card" aria-labelledby="sheet-title">
        <div class="info-head">
          <h2 id="sheet-title" class="section-title">訂單內容</h2>
          <div class="actions">
            <button v-if="actions.cancel" type="button" class="btn-quiet" @click="openCancel">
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
                  order.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <table class="sheet head-sheet">
          <caption class="sr-only">
            訂單基本資料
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
                {{ order.customer.name }}
                <span class="mono sub">{{ order.customer.customerCode }}</span>
              </td>
              <th scope="row">要求交期</th>
              <td class="mono">
                {{ order.requestedDeliveryDate ? formatDate(order.requestedDeliveryDate) : '—' }}
              </td>
            </tr>
            <tr>
              <th scope="row">客戶單號</th>
              <td class="mono">{{ order.customerOrderNumber || '—' }}</td>
              <th scope="row">交貨方式</th>
              <td>{{ DELIVERY_METHOD_LABELS[order.deliveryMethod] ?? '—' }}</td>
            </tr>
            <tr>
              <th scope="row">負責業務</th>
              <td>{{ order.responsibleSales?.name ?? '—' }}</td>
              <th scope="row">收貨人／電話</th>
              <td>
                <template v-if="isPickup">—</template>
                <template v-else>
                  {{ order.contactName || '—' }}
                  <span class="mono sub">{{ order.contactPhone }}</span>
                </template>
              </td>
            </tr>
            <tr>
              <th scope="row">付款條件</th>
              <td>{{ order.paymentTerm ? paymentTermLabel(order.paymentTerm) : '—' }}</td>
              <th scope="row">交貨地址</th>
              <td>{{ isPickup ? '—' : order.deliveryAddress || '—' }}</td>
            </tr>
            <tr>
              <th scope="row">備註</th>
              <td colspan="3">{{ order.remark || '—' }}</td>
            </tr>
          </tbody>
        </table>

        <!-- 明細上方：左邊是價格說明，右邊（未稅金額那一側）是查看每一行交期的按鈕 -->
        <div class="lines-head">
          <p class="head-note">
            {{ isDraftLike ? '價格與金額依訂單日期試算' : '價格與金額為送審當時的紀錄' }}
          </p>
          <button type="button" class="btn-quiet" @click="isDeliveryDatesOpen = true">
            <AppIcon name="cal" :size="15" />預計交期
          </button>
        </div>
        <div class="sheet-wrap">
          <table class="sheet">
            <caption class="sr-only">
              訂單明細
            </caption>
            <thead>
              <tr>
                <th scope="col" class="no">#</th>
                <th scope="col">客戶料號</th>
                <th scope="col">品名</th>
                <th scope="col" class="num">數量</th>
                <th scope="col" class="num">基準數量</th>
                <th scope="col" class="num">未稅單價</th>
                <th scope="col" class="num">未稅金額</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in order.lines" :key="l.id">
                <td class="no mono">{{ l.lineNo }}</td>
                <td class="mono">{{ l.customerItemCode }}</td>
                <td>
                  {{ l.itemName }}
                  <span class="mono sub">{{ l.itemCode }}</span>
                </td>
                <td class="num">
                  <span class="mono">{{ qty(l.quantity) }}</span> {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num">
                  <span class="mono">{{ qty(l.baseQty) }}</span>
                  {{ unitLabel(units, l.baseUnit) }}
                </td>
                <td class="num mono">
                  <span v-if="l.unitPriceExcludingTax == null" class="missing">無生效價格</span>
                  <template v-else>{{ formatMoney(l.unitPriceExcludingTax) }}</template>
                </td>
                <td class="num mono">
                  {{
                    l.lineAmountExcludingTax == null ? '—' : formatMoney(l.lineAmountExcludingTax)
                  }}
                </td>
              </tr>
              <tr v-if="!order.lines.length">
                <td colspan="7" class="state">尚無明細</td>
              </tr>
              <tr v-for="c in cancelled" :key="c.key" class="cancelled">
                <td class="no mono">{{ c.lineNo }}</td>
                <td class="mono">{{ c.customerItemCode }}</td>
                <td>
                  餘量取消 <span class="mono">{{ c.cancellationNumber }}</span
                  >・{{ formatDate(c.approvedAt) }}
                  核准
                </td>
                <td class="num">
                  <span class="mono">−{{ qty(c.quantity) }}</span> {{ unitLabel(units, c.unit) }}
                </td>
                <td class="num">
                  <span class="mono">−{{ qty(c.baseQty) }}</span>
                  {{ unitLabel(units, c.baseUnit) }}
                </td>
                <td class="num mono">
                  {{ c.unitPrice == null ? '—' : formatMoney(c.unitPrice) }}
                </td>
                <td></td>
              </tr>
            </tbody>
            <!-- 有已核准的取消時：原始未稅合計 → 後端算好的有效金額（未稅、稅額、含稅） -->
            <tfoot v-if="hasEffectiveAmounts">
              <tr>
                <th scope="row" colspan="6">原始未稅合計</th>
                <td class="num mono">{{ formatMoney(order.untaxedAmount) }}</td>
              </tr>
              <tr>
                <th scope="row" colspan="6">扣除取消後未稅合計</th>
                <td class="num mono">{{ formatMoney(order.effectiveUntaxedAmount) }}</td>
              </tr>
              <tr>
                <th scope="row" colspan="6">稅額</th>
                <td class="num mono">{{ formatMoney(order.effectiveTaxAmount) }}</td>
              </tr>
              <tr class="grand">
                <th scope="row" colspan="6">含稅總額</th>
                <td class="num mono">{{ formatMoney(order.effectiveTotalAmount) }}</td>
              </tr>
            </tfoot>
            <tfoot v-else>
              <tr>
                <th scope="row" colspan="6">未稅合計</th>
                <td class="num mono">
                  {{ order.untaxedAmount == null ? '—' : formatMoney(order.untaxedAmount) }}
                </td>
              </tr>
              <tr>
                <th scope="row" colspan="6">稅額</th>
                <td class="num mono">
                  {{ order.taxAmount == null ? '—' : formatMoney(order.taxAmount) }}
                </td>
              </tr>
              <tr class="grand">
                <th scope="row" colspan="6">含稅總額</th>
                <td class="num mono">
                  {{ order.totalAmount == null ? '—' : formatMoney(order.totalAmount) }}
                </td>
              </tr>
            </tfoot>
          </table>
        </div>
      </section>

      <!-- 供應狀態：核准後才有，數量皆為庫存基準單位 -->
      <section v-if="hasSupply" class="card" aria-labelledby="supply-title">
        <div class="card-head">
          <h3 id="supply-title">
            <AppIcon name="box" />供應狀態<span class="head-caption">以庫存基準單位顯示</span>
          </h3>
          <div class="head-tools">
            <button
              v-if="actions.transferToPurchase"
              type="button"
              class="btn"
              @click="transferDialog.open()"
            >
              <span class="lead"><AppIcon name="cart" :size="15" />轉採購單</span>
            </button>
            <button
              v-if="canRequestCancellation"
              type="button"
              class="btn"
              @click="openCancellation"
            >
              <span class="lead"><AppIcon name="ret" :size="15" />申請餘量取消</span>
            </button>
            <button v-if="actions.notifyDelivery" type="button" class="btn" @click="openNotify">
              <span class="lead"><AppIcon name="truck" :size="15" />通知出貨</span>
            </button>
          </div>
        </div>
        <div class="table-wrap">
          <table class="table supply-table">
            <caption class="sr-only">
              每筆明細的供應狀態
            </caption>
            <thead>
              <tr>
                <th scope="col">#</th>
                <th scope="col">客戶料號</th>
                <th scope="col">單位</th>
                <th v-for="c in SUPPLY_COLUMNS" :key="c.key" scope="col" class="num">
                  {{ c.label }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in order.lines" :key="l.id">
                <td class="mono">{{ l.lineNo }}</td>
                <td class="mono">{{ l.customerItemCode }}</td>
                <td>{{ unitLabel(units, l.baseUnit) }}</td>
                <!-- 0 用淡色，有數字的才顯眼；尚待規劃有量是缺口、已取消有量都用紅色 -->
                <td
                  v-for="c in SUPPLY_COLUMNS"
                  :key="c.key"
                  class="num mono"
                  :class="{
                    'qty-zero': !Number(l.supply?.[c.key]),
                    shortage: c.key === 'unplannedQty' && Number(l.supply?.[c.key]) > 0,
                    'qty-cancelled': c.key === 'cancelledQty' && Number(l.supply?.[c.key]) > 0,
                  }"
                >
                  {{ qty(l.supply?.[c.key]) }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="supply-note">
          <AppIcon name="info" :size="14" />排定出貨已包含在庫存預留中；已取消僅計入已核准的數量。
        </p>
      </section>

      <!-- 餘量取消紀錄：有申請時才出現；申請按鈕放在供應狀態。每筆可以展開看取消了哪幾行 -->
      <section v-if="cancellationRecords.length" class="card" aria-labelledby="cancel-title">
        <div class="card-head">
          <h3 id="cancel-title"><AppIcon name="ret" />餘量取消紀錄</h3>
        </div>
        <div class="table-wrap">
          <table class="table cancellation-table">
            <caption class="sr-only">
              此訂單的餘量取消申請
            </caption>
            <thead>
              <tr>
                <th scope="col">申請編號</th>
                <th scope="col">取消內容</th>
                <th scope="col">原因</th>
                <th scope="col">狀態</th>
                <th scope="col">申請日期</th>
                <th scope="col" class="toggle-cell"><span class="sr-only">明細</span></th>
              </tr>
            </thead>
            <tbody>
              <template v-for="c in cancellationRecords" :key="c.id">
                <tr>
                  <td class="mono">{{ c.cancellationNumber }}</td>
                  <td>
                    <template v-if="c.lines.length">
                      <span class="mono">{{ c.lines[0].customerItemCode }}</span>
                      <b class="mono cancel-qty">{{ qty(c.lines[0].quantity) }}</b>
                      {{ unitLabel(units, c.lines[0].unit) }}
                      <div v-if="c.lines.length > 1" class="sub">
                        另 {{ c.lines.length - 1 }} 筆明細
                      </div>
                    </template>
                    <template v-else>—</template>
                  </td>
                  <td>
                    <p class="reason-short" :title="c.reason">{{ c.reason || '—' }}</p>
                  </td>
                  <td><StatusTag map="soCancellation" :code="c.status" /></td>
                  <td class="mono">{{ formatDate(c.createdAt) }}</td>
                  <td class="toggle-cell">
                    <button
                      type="button"
                      class="link-toggle"
                      :aria-expanded="isCancellationOpen(c.id)"
                      :aria-controls="`cancellation-details-${c.id}`"
                      :aria-label="`${isCancellationOpen(c.id) ? '收合' : '查看'} ${c.cancellationNumber} 的取消內容`"
                      @click="toggleCancellation(c.id)"
                    >
                      {{ isCancellationOpen(c.id) ? '收合' : '查看' }}
                      <AppIcon name="chevron" :size="14" />
                    </button>
                  </td>
                </tr>
                <tr v-show="isCancellationOpen(c.id)" class="cancellation-expanded">
                  <td colspan="6">
                    <div
                      :id="`cancellation-details-${c.id}`"
                      class="cancellation-details"
                      role="region"
                      :aria-label="`${c.cancellationNumber} 的取消內容`"
                    >
                      <dl class="cancellation-meta">
                        <div>
                          <dt>申請日期</dt>
                          <dd class="mono">{{ formatDate(c.createdAt) }}</dd>
                        </div>
                        <div>
                          <dt>核准日期</dt>
                          <dd class="mono">{{ c.approvedAt ? formatDate(c.approvedAt) : '—' }}</dd>
                        </div>
                      </dl>
                      <table class="table cancellation-lines">
                        <caption class="sr-only">
                          {{
                            c.cancellationNumber
                          }}
                          的取消明細
                        </caption>
                        <thead>
                          <tr>
                            <th scope="col">訂單行號</th>
                            <th scope="col">客戶料號</th>
                            <th scope="col" class="num">申請取消數量</th>
                            <th scope="col" class="num">換算基準數量</th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr v-for="line in c.lines" :key="line.id">
                            <td class="mono">{{ line.lineNo }}</td>
                            <td class="mono">{{ line.customerItemCode }}</td>
                            <td class="num">
                              <span class="mono">{{ qty(line.quantity) }}</span>
                              {{ unitLabel(units, line.unit) }}
                            </td>
                            <td class="num">
                              <span class="mono">{{ qty(line.baseQty) }}</span>
                              {{ unitLabel(units, line.baseUnit) }}
                            </td>
                          </tr>
                          <tr v-if="!c.lines.length">
                            <td colspan="4" class="state">無取消明細</td>
                          </tr>
                        </tbody>
                      </table>
                      <dl class="cancellation-meta reason-full">
                        <div>
                          <dt>取消原因</dt>
                          <dd>{{ c.reason || '—' }}</dd>
                        </div>
                      </dl>
                    </div>
                  </td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>
      </section>

      <!-- 關聯單據：這張訂單的出貨單，直的時間線，依通知先後（後端排序）；有出貨單才出現 -->
      <section
        v-if="canViewDeliveries && deliveryPage?.content.length"
        class="card"
        aria-labelledby="related-title"
      >
        <div class="card-head">
          <h3 id="related-title"><AppIcon name="truck" />關聯單據</h3>
        </div>
        <ol class="timeline">
          <li
            v-for="d in deliveryPage.content"
            :key="d.id"
            class="node"
            :class="`is-${d.status.toLowerCase()}`"
          >
            <span class="node-dot" aria-hidden="true"></span>
            <div class="node-body">
              <div class="node-title">
                <span class="node-type">出貨單</span>
                <RouterLink
                  :to="{ name: 'deliveryOrderDetail', params: { id: d.id } }"
                  class="doc-link mono"
                >
                  {{ d.doNumber }}
                </RouterLink>
                <StatusTag map="do" :code="d.status" />
              </div>
              <p class="node-meta">
                通知 {{ formatDate(d.createdAt) }}・預計出貨 {{ formatDate(d.plannedShipmentDate) }}
                <template v-if="d.actualShipmentDate"
                  >・實際出貨 {{ formatDate(d.actualShipmentDate) }}</template
                >
              </p>
            </div>
          </li>
        </ol>
      </section>

      <section class="card detail-tabs" aria-label="核准紀錄">
        <el-tabs model-value="history">
          <el-tab-pane label="核准紀錄" name="history">
            <div class="history-pane">
              <ApprovalHistorySection
                ref="historySection"
                accordion
                target-type="SALES_ORDER"
                :target-id="order.id"
                :created-at="order.createdAt"
              />
            </div>
          </el-tab-pane>
        </el-tabs>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state page-placeholder">
      <span class="loading-hint">載入中…</span>
    </p>
  </div>

  <!-- 預計交期：每一行的交期。行自己有填交期的標「自訂」，沒填的沿用表頭的要求交期 -->
  <el-drawer
    v-model="isDeliveryDatesOpen"
    class="form-drawer"
    direction="rtl"
    size="min(560px, 100vw)"
    append-to-body
  >
    <template #header>
      <h2 class="drawer-title">
        預計交期 <span class="mono drawer-code">{{ order?.soNumber }}</span>
      </h2>
      <p class="drawer-lead">
        整張訂單的要求交期：<span class="mono">{{
          order?.requestedDeliveryDate ? formatDate(order.requestedDeliveryDate) : '未填'
        }}</span
        >。未另填交期的明細沿用此日期。
      </p>
    </template>
    <table v-if="order" class="table delivery-dates">
      <caption class="sr-only">
        每一行明細的交期
      </caption>
      <thead>
        <tr>
          <th scope="col">#</th>
          <th scope="col">客戶料號・品名</th>
          <th scope="col" class="num">數量</th>
          <th scope="col">交期</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="l in order.lines" :key="l.id">
          <td class="mono">{{ l.lineNo }}</td>
          <td>
            <div class="mono">{{ l.customerItemCode }}</div>
            <div class="sub">{{ l.itemName }}</div>
          </td>
          <td class="num">
            <span class="mono">{{ qty(l.quantity) }}</span> {{ unitLabel(units, l.unit) }}
          </td>
          <td>
            <span class="mono">{{ l.deliveryDate ? formatDate(l.deliveryDate) : '未填' }}</span>
            <div class="sub">{{ l.requestedDeliveryDate ? '此行自訂' : '沿用訂單交期' }}</div>
          </td>
        </tr>
        <tr v-if="!order.lines.length">
          <td colspan="4" class="state">尚無明細</td>
        </tr>
      </tbody>
    </table>
  </el-drawer>

  <SalesOrderFormDialog
    ref="formDialog"
    :customers="customerPage?.content ?? []"
    :units="units ?? []"
    @saved="handleSaved"
  />
  <SalesOrderCancellationDialog
    ref="cancellationDialog"
    :order="order"
    :units="units ?? []"
    :cancellations="cancellations ?? []"
    @saved="handleCancellationSaved"
    @changed="loadCancellations"
  />

  <DeliveryOrderNotifyDialog
    ref="notifyDialog"
    :order="order"
    :units="units ?? []"
    @saved="handleNotified"
  />

  <PurchaseOrderTransferDialog
    ref="transferDialog"
    :order="order"
    :units="units ?? []"
    @saved="handleTransferred"
  />

  <ConfirmDialog
    :open="openDialog === 'cancel'"
    title="放棄草稿"
    :description="`放棄後「${order?.soNumber ?? ''}」將改為已放棄，無法再修改或送審；資料將保留於「已放棄」分頁。`"
    confirm-label="確認放棄"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancel' : ''"
    @confirm="confirmCancel"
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

/* 待核准餘量取消卡片裡的取消明細 */
.cancel-lines {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 20px;
  margin: 6px 0 0;
  padding: 0;
  list-style: none;
  font-size: 13.5px;
  font-weight: 400;
  color: var(--ink-2);
}

.cancel-lines b {
  color: var(--danger);
}

.warnings {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0 4px;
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

.info {
  padding: 20px 24px 22px;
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

/* 訂單內容：格線表格，基本資料與明細同一張單 */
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

/* 已核准的餘量取消 */
.sheet .cancelled th,
.sheet .cancelled td {
  color: var(--danger);
}

.sheet .grand td {
  font-size: 17px;
}

.head-note {
  margin: 16px 0 6px;
}

.sub {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--ink-3);
}

.head-note {
  font-size: 12.5px;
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

/* 供應狀態的欄與欄之間用灰線分開 */
.supply-table th + th,
.supply-table td + td {
  border-left: 1px solid var(--line-soft);
}

.supply-note {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  margin: 0;
  padding: 8px 20px 12px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.supply-note .icon {
  flex: none;
}

/* 標題旁的小字說明 */
.head-caption {
  font-size: 12.5px;
  font-weight: 400;
  color: var(--ink-3);
}

/* 供應狀態的數量：0 用淡色，已取消有量用紅色 */
.supply-table .qty-zero {
  color: var(--ink-muted);
}

.supply-table .qty-cancelled {
  color: var(--danger);
}

/* 餘量取消紀錄 */
.cancellation-table > thead > tr > th:nth-child(1) {
  width: 170px;
}

.cancellation-table > thead > tr > th:nth-child(2) {
  width: 26%;
}

.cancellation-table > thead > tr > th:nth-child(4) {
  width: 110px;
}

.cancellation-table > thead > tr > th:nth-child(5) {
  width: 130px;
}

.cancellation-table .toggle-cell {
  width: 88px;
  text-align: right;
  white-space: nowrap;
}

.cancel-qty {
  margin-left: 10px;
  color: var(--danger);
}

.reason-short {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.link-toggle {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 6px;
  border: 0;
  border-radius: var(--r-xs);
  background: transparent;
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
}

.link-toggle:hover {
  background: var(--accent-soft);
}

.link-toggle[aria-expanded='true'] .icon {
  transform: rotate(180deg);
}

/* 展開的明細：淡底色，和上面的申請列分開 */
.cancellation-table > tbody > tr.cancellation-expanded > td,
.cancellation-table > tbody > tr.cancellation-expanded:hover > td {
  padding: 0;
  background: var(--subtle);
}

.cancellation-details {
  padding: 14px 20px 16px;
}

.cancellation-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 28px;
  margin: 0 0 10px;
  font-size: 13px;
}

.cancellation-meta > div {
  display: flex;
  gap: 8px;
}

.cancellation-meta dt {
  flex: none;
  color: var(--ink-3);
}

.cancellation-meta dd {
  margin: 0;
  color: var(--ink);
}

.cancellation-meta.reason-full {
  margin: 10px 0 0;
}

.cancellation-meta.reason-full dd {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.cancellation-lines {
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: #fff;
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

.shortage {
  font-weight: 700;
  color: var(--danger);
}

/* 明細上方：說明在左、「預計交期」按鈕在右 */
.lines-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px 16px;
  margin: 12px 0 6px;
}

.lines-head .head-note {
  margin: 0;
}

/* 預計交期抽屜 */
.drawer-title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.drawer-code {
  margin-left: 8px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-3);
}

.drawer-lead {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink-3);
}

/* 行號、數量、交期給固定寬度，日期不換行；剩下的給品名，品名太長就換行 */
.delivery-dates {
  table-layout: fixed;
}

.delivery-dates td {
  overflow-wrap: anywhere;
}

.delivery-dates th:nth-child(1) {
  width: 44px;
}

.delivery-dates th:nth-child(3) {
  width: 96px;
}

.delivery-dates th:nth-child(4) {
  width: 116px;
}

.delivery-dates td:nth-child(3),
.delivery-dates td:nth-child(4) {
  white-space: nowrap;
}

.delivery-dates th {
  font-family: var(--font-sans);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: var(--ink-2);
}

.delivery-dates td {
  border-bottom: 1px solid var(--line);
  font-size: 14px;
}

.delivery-dates tbody tr:last-child td {
  border-bottom: 1px solid var(--line);
}

/* 分頁籤卡片：分頁籤列貼齊卡片上緣，核准紀錄是風琴式（一輪一列，點開看經過與意見） */
.detail-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 20px;
}

.history-pane {
  padding: 14px 20px 10px;
}

.state {
  padding: 32px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

/* 關聯單據：直的時間線，圓點顏色跟出貨單狀態走 */
.timeline {
  margin: 0;
  padding: 16px 20px 6px;
  list-style: none;
}

.node {
  position: relative;
  display: flex;
  gap: 14px;
  padding-bottom: 16px;
}

.node:not(:last-child)::before {
  content: '';
  position: absolute;
  top: 18px;
  bottom: 0;
  left: 6px;
  width: 2px;
  background: var(--line);
}

.node-dot {
  flex: none;
  width: 14px;
  height: 14px;
  margin-top: 4px;
  border: 2px solid var(--accent);
  border-radius: 50%;
  background: var(--card);
}

.node.is-posted .node-dot {
  border-color: var(--success);
  background: var(--success);
}

.node.is-ready .node-dot {
  background: var(--accent);
}

.node.is-voided .node-dot {
  border-color: var(--ink-muted);
  background: var(--ink-muted);
}

.node-title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.node-type {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
}

.node-meta {
  margin-top: 2px;
  font-size: 12.5px;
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
