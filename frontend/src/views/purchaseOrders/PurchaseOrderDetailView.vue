<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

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
import ApprovalHistorySection from '@/components/approvals/ApprovalHistorySection.vue'
import ApprovalReturnNotice from '@/components/approvals/ApprovalReturnNotice.vue'
import ApprovalReviewCard from '@/components/approvals/ApprovalReviewCard.vue'
import PurchaseOrderFormDialog from '@/components/purchaseOrders/PurchaseOrderFormDialog.vue'
import PurchaseRelatedDocumentDrawer from '@/components/purchaseOrders/PurchaseRelatedDocumentDrawer.vue'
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
const historySection = ref(null)
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => purchaseOrderActions(po.value, authStore))
const isDraftLike = computed(() => ['DRAFT', 'RETURNED'].includes(po.value?.status))
const steps = computed(() => (po.value ? purchaseOrderSteps(po.value) : []))
const canViewOrders = authStore.hasPermission('SO_VIEW')
const canViewReceipts = authStore.hasPermission('GOODS_RECEIPT_VIEW')

// 關聯單據預覽：點來源銷售單或收貨編號，從右邊滑出抽屜看重點，不離開這張採購單。
// 連結本身還是真的網址，所以按住 Cmd／Ctrl 點或用滑鼠中鍵，仍然可以另開分頁看完整單據。
const router = useRouter()
const relatedDocumentDrawer = ref(null)
const hrefOf = (name, id) => router.resolve({ name, params: { id } }).href
function openRelatedPreview(event, target) {
  if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
  event.preventDefault()
  relatedDocumentDrawer.value?.open(target)
}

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
      return '此為草稿；送審前須填妥預計到貨日及每一行的單價。'
    case 'PENDING_APPROVAL':
      return '等待採購主管核准；核准後產生正式 PDF，即視為向供應商下單。'
    case 'APPROVED':
      return '已下單，等待供應商到貨；到貨後由倉管驗收入庫。'
    case 'PARTIALLY_RECEIVED':
      return '部分到貨；若剩餘數量不再等待，可短收結案。'
    case 'CLOSED':
      return po.value.shortClose ? '已短收結案，未到貨的數量不再等待。' : '已全部到貨結案。'
    case 'CANCELLED':
      return po.value.cancellation ? '已取消，正式 PDF 已作廢。' : '草稿已放棄，無法再修改或送審。'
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
  else historySection.value?.reload()
}

// 核准或退回後：重新載入資料與核准紀錄
function handleDecided() {
  reload()
  historySection.value?.reload()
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
        <div class="title-row">
          <h1>
            <span class="mono">{{ po.poNumber }}</span>
            <StatusTag map="po" :code="po.status" />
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
                po.status === 'CANCELLED' ? '匯出採購單（已作廢）' : '匯出採購單'
              }}
            </span>
          </button>
        </div>
        <!-- 狀態提示用一行彩色字，不用底色框；退回時附上核准紀錄裡最新的退回原因 -->
        <ApprovalReturnNotice
          v-if="po.status === 'RETURNED'"
          target-type="PURCHASE_ORDER"
          :target-id="po.id"
        />
        <!-- 主管看得到下面的待核准卡片，就不再顯示「等待核准」提示 -->
        <p v-else-if="statusNotice && !actions.approve" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
        <p v-if="closure" class="closure">
          {{ closure.label }}：{{ closure.reason }}
          <span class="sub">{{ closure.by?.name ?? '—' }}・{{ formatDateTime(closure.at) }}</span>
        </p>
      </header>

      <!-- 待核准：採購主管在這頁直接核准或退回 -->
      <ApprovalReviewCard
        v-if="actions.approve"
        target-type="PURCHASE_ORDER"
        :target-id="po.id"
        :target-label="po.poNumber"
        @decided="handleDecided"
      />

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
          {{ isDraftLike ? '草稿金額為試算值，於送審時保存' : '金額為送審時保存的未稅金額' }}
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
                    <a
                      v-if="canViewOrders"
                      :href="hrefOf('salesOrderDetail', l.source.salesOrderId)"
                      class="doc-link mono"
                      aria-haspopup="dialog"
                      :aria-label="`預覽銷售訂單 ${l.source.salesOrderNumber} 第 ${l.source.salesOrderLineNo} 行`"
                      @click="
                        openRelatedPreview($event, {
                          type: 'salesOrder',
                          id: l.source.salesOrderId,
                          number: l.source.salesOrderNumber,
                          lineNo: l.source.salesOrderLineNo,
                        })
                      "
                    >
                      {{ l.source.salesOrderNumber }}
                    </a>
                    <span v-else class="mono">{{ l.source.salesOrderNumber }}</span>
                    <span class="sub mono">#{{ l.source.salesOrderLineNo }}</span>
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
                <td colspan="7" class="state">尚無明細</td>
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

      <!-- 收貨進度與收貨紀錄：核准後才有，左右並排（窄螢幕改上下排）。數量皆為庫存基準單位，只有合格數量算收貨 -->
      <div v-if="po.approvedAt" class="card receiving">
        <section class="receiving-panel" aria-labelledby="receive-title">
          <div class="card-head">
            <h3 id="receive-title"><AppIcon name="inbound" />收貨進度</h3>
            <div class="head-tools">
              <button v-if="actions.cancel" type="button" class="btn" @click="open('cancel')">
                <span class="lead"><AppIcon name="trash" :size="15" />取消採購單</span>
              </button>
              <button
                v-if="actions.closeShort"
                type="button"
                class="btn"
                @click="open('closeShort')"
              >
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
          <p class="receive-note">數量以庫存基準單位顯示，僅合格數量計入收貨</p>
        </section>

        <section class="receiving-panel receipts-panel" aria-labelledby="receipts-title">
          <div class="card-head">
            <h3 id="receipts-title"><AppIcon name="list" />收貨紀錄</h3>
          </div>
          <div class="table-wrap">
            <table class="table">
              <caption class="sr-only">
                此採購單的收貨紀錄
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
                    <a
                      v-if="canViewReceipts"
                      :href="hrefOf('goodsReceiptDetail', r.id)"
                      class="doc-link mono"
                      aria-haspopup="dialog"
                      :aria-label="`預覽收貨單 ${r.receiptNumber}`"
                      @click="
                        openRelatedPreview($event, {
                          type: 'goodsReceipt',
                          id: r.id,
                          number: r.receiptNumber,
                        })
                      "
                    >
                      {{ r.receiptNumber }}
                    </a>
                    <span v-else class="mono">{{ r.receiptNumber }}</span>
                  </td>
                  <td class="mono">{{ formatDate(r.receivedDate) }}</td>
                </tr>
                <tr v-if="!po.receipts.length">
                  <td colspan="2" class="state">尚無收貨紀錄</td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </div>

      <section class="card detail-tabs" aria-label="核准紀錄">
        <el-tabs model-value="history">
          <el-tab-pane label="核准紀錄" name="history">
            <div class="history-pane">
              <ApprovalHistorySection
                ref="historySection"
                accordion
                target-type="PURCHASE_ORDER"
                :target-id="po.id"
                :created-at="po.createdAt"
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

  <PurchaseRelatedDocumentDrawer ref="relatedDocumentDrawer" :units="units ?? []" />

  <PurchaseOrderFormDialog
    ref="formDialog"
    :suppliers="supplierPage?.content ?? []"
    :units="units ?? []"
    @saved="handleSaved"
  />
  <ConfirmDialog
    :open="openDialog === 'cancelDraft'"
    title="放棄草稿"
    :description="`放棄後「${po?.poNumber ?? ''}」將改為已取消，無法再修改或送審；關聯訂單的數量將回到尚待規劃。`"
    confirm-label="確認放棄"
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancelDraft' : ''"
    @confirm="confirmCancelDraft"
  />
  <ReasonDialog
    :open="openDialog === 'cancel'"
    :title="`取消 ${po?.poNumber ?? ''}`"
    description="取消後此採購單不再等待供應商出貨，正式 PDF 將作廢。僅尚未收貨的採購單可取消。"
    confirm-label="確認取消"
    placeholder="請說明取消原因，例如：供應商無法供貨"
    danger
    :is-submitting="isSubmitting"
    :error="commandError"
    @update:open="openDialog = $event ? 'cancel' : ''"
    @confirm="confirmCancel"
  />
  <ReasonDialog
    :open="openDialog === 'closeShort'"
    :title="`短收結案 ${po?.poNumber ?? ''}`"
    description="結案後未到貨的數量不再等待，此採購單將改為已結案；已收貨的部分不受影響。"
    confirm-label="確認結案"
    placeholder="請說明不再等待的原因，例如：供應商停產"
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

/* 收貨進度｜收貨紀錄：左右 3:2，中間一條分隔線；窄螢幕改上下排 */
.receiving {
  display: grid;
  grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
}

.receiving-panel {
  min-width: 0;
  padding-bottom: 14px;
}

.receipts-panel {
  border-left: 1px solid var(--line);
}

/* 兩張表格左右各縮一樣的距離：欄位橫條短一點，不會在中間連成一條，兩邊留白也對稱 */
.receiving .table-wrap {
  margin: 0 20px;
}

/* 說明文字的右邊對齊表格右緣；下面的留白交給外層 */
.receiving .receive-note {
  padding-bottom: 0;
}

/* 兩邊的標題列一樣高（左邊有按鈕時會比較高） */
.receiving .card-head {
  min-height: 57px;
}

/* 分頁籤卡片：分頁籤列貼齊卡片上緣，核准紀錄是風琴式（一輪一列，點開看經過與意見） */
.detail-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 20px;
}

.history-pane {
  padding: 14px 20px 10px;
}

@media (max-width: 1100px) {
  .receiving {
    grid-template-columns: minmax(0, 1fr);
  }

  .receipts-panel {
    border-top: 1px solid var(--line);
    border-left: 0;
  }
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
