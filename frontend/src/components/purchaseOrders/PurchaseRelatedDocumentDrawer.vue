<script setup>
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { RouterLink } from 'vue-router'

import { fetchGoodsReceipt } from '@/api/goodsReceipts'
import { fetchSalesOrder } from '@/api/salesOrders'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { formatDate } from '@/utils/format'

// 採購單詳情的「關聯單據預覽」抽屜：點來源銷售單或收貨編號時，從右邊滑出來看重點，不用離開採購單。
// 父元件用 ref 呼叫 open({ type, id, number, lineNo })：type 是 salesOrder 或 goodsReceipt，
// lineNo 是採購來源的銷售單行號（會在明細裡標出「來源」那一行）。
// 資料用原本的詳情 API（GET /sales-orders/{id}、GET /goods-receipts/{id}），權限也照原本的；
// 抽屜下即可以開啟完整的單據頁。
defineProps({ units: { type: Array, default: () => [] } })

const documentTypes = {
  salesOrder: {
    label: '銷售訂單',
    permission: 'SO_VIEW',
    route: 'salesOrderDetail',
    fetch: fetchSalesOrder,
  },
  goodsReceipt: {
    label: '收貨單',
    permission: 'GOODS_RECEIPT_VIEW',
    route: 'goodsReceiptDetail',
    fetch: fetchGoodsReceipt,
  },
}
const authStore = useAuthStore()
const visible = ref(false)
const target = shallowRef(null) // 要預覽哪一張：{ type, id, number, lineNo }
const document = shallowRef(null) // 後端回傳的單據詳情
const error = shallowRef(null)
const loading = ref(false)
const content = ref(null)
let requestVersion = 0 // 只採用最後一次查詢的結果

const definition = computed(() => documentTypes[target.value?.type])
const canView = computed(
  () => !!definition.value && authStore.hasPermission(definition.value.permission),
)
const isSalesOrder = computed(() => target.value?.type === 'salesOrder')
const lines = computed(() => document.value?.lines ?? [])
const sourceLine = computed(
  () => isSalesOrder.value && lines.value.find((line) => line.lineNo === target.value?.lineNo),
)
const exceptions = computed(() =>
  isSalesOrder.value ? [] : lines.value.filter((line) => line.exceptionReason),
)
const fullRoute = computed(() =>
  definition.value && target.value
    ? { name: definition.value.route, params: { id: target.value.id } }
    : null,
)
const documentNumber = computed(
  () => document.value?.soNumber ?? document.value?.receiptNumber ?? target.value?.number,
)
const errorTitle = computed(() => {
  if (error.value?.status === 403) return '無權限查看此單據'
  if (error.value?.status === 404) return '找不到此單據，或您沒有查看權限'
  return '暫時無法載入單據'
})
const canRetry = computed(() => canView.value && ![401, 403, 404].includes(error.value?.status))

function revokePreview() {
  requestVersion += 1
  document.value = null
  loading.value = false
  error.value = { status: 403 }
}

watch(canView, (allowed) => {
  if (visible.value && !allowed) revokePreview()
})

async function focusSourceLine() {
  await nextTick()
  if (!visible.value || !sourceLine.value) return
  const row = content.value?.querySelector('[data-source-line="true"]')
  const body = row?.closest('.el-drawer__body')
  if (!row || !body) return
  const rowRect = row.getBoundingClientRect()
  const bodyRect = body.getBoundingClientRect()
  // 只捲動抽屜裡面，後面採購單頁面的捲動位置不動
  if (rowRect.bottom > bodyRect.bottom || rowRect.top < bodyRect.top) {
    body.scrollTop += rowRect.top - bodyRect.top - 60
  }
}

async function loadDocument() {
  const version = ++requestVersion
  document.value = null
  error.value = null
  if (!canView.value) {
    revokePreview()
    return
  }
  const currentTarget = target.value
  const fetchDocument = definition.value.fetch
  loading.value = true
  try {
    const result = await fetchDocument(currentTarget.id)
    if (version !== requestVersion || !visible.value || !canView.value) return
    if (!result) {
      error.value = { status: 404 }
      return
    }
    document.value = result
  } catch (cause) {
    if (version === requestVersion && visible.value) error.value = cause
  } finally {
    if (version === requestVersion) {
      loading.value = false
      await focusSourceLine()
    }
  }
}

function open(nextTarget) {
  if (!documentTypes[nextTarget.type]) return
  target.value = { ...nextTarget }
  visible.value = true
  loadDocument()
}

// 關閉或換另一張單據時，前一次查詢就算比較晚回來，也不能蓋掉現在這一張
watch(
  visible,
  (isVisible) => {
    if (isVisible) return
    requestVersion += 1
    loading.value = false
    document.value = null
    error.value = null
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  requestVersion += 1
})

defineExpose({ open })
</script>

<template>
  <el-drawer
    v-model="visible"
    :title="`${definition?.label ?? '單據'}預覽`"
    class="form-drawer"
    direction="rtl"
    size="min(880px, 100vw)"
    append-to-body
    destroy-on-close
    @opened="focusSourceLine"
  >
    <template #header="{ titleId }">
      <h2 :id="titleId" class="title">{{ definition?.label }}預覽</h2>
    </template>

    <div ref="content" class="preview-content" :aria-busy="loading">
      <div class="document-heading">
        <h3 class="document-number">{{ documentNumber }}</h3>
        <StatusTag
          v-if="document && canView"
          :map="isSalesOrder ? 'so' : 'receipt'"
          :code="isSalesOrder ? document.status : 'POSTED'"
        />
      </div>

      <div v-if="loading" class="preview-state loading-hint" role="status">正在載入單據…</div>
      <div v-else-if="error" class="preview-state" role="alert">
        <AppIcon :name="error.status === 403 ? 'info' : 'alert'" :size="24" />
        <strong>{{ errorTitle }}</strong>
        <p v-if="error.status === 403">請聯絡系統管理員確認查看權限。</p>
        <p v-else-if="canRetry">{{ error.message || '請稍後重新載入。' }}</p>
        <el-button v-if="canRetry" @click="loadDocument">重新載入</el-button>
      </div>

      <template v-else-if="document && canView">
        <dl v-if="isSalesOrder" class="document-facts">
          <div>
            <dt>客戶</dt>
            <dd>
              {{ document.customer?.name ?? '—'
              }}<span class="secondary code">{{ document.customer?.customerCode }}</span>
            </dd>
          </div>
          <div>
            <dt>要求交期</dt>
            <dd class="date">{{ formatDate(document.requestedDeliveryDate) }}</dd>
          </div>
          <div>
            <dt>負責業務</dt>
            <dd>{{ document.responsibleSales?.name ?? '—' }}</dd>
          </div>
          <div>
            <dt>訂單日期</dt>
            <dd class="date">{{ formatDate(document.orderDate) }}</dd>
          </div>
          <div v-if="document.customerOrderNumber">
            <dt>客戶單號</dt>
            <dd>{{ document.customerOrderNumber }}</dd>
          </div>
        </dl>
        <dl v-else class="document-facts">
          <div>
            <dt>供應商</dt>
            <dd>
              {{ document.supplierName ?? '—'
              }}<span class="secondary code">{{ document.supplierCode }}</span>
            </dd>
          </div>
          <div>
            <dt>到貨日</dt>
            <dd class="date">{{ formatDate(document.receivedDate) }}</dd>
          </div>
          <div>
            <dt>採購單</dt>
            <dd class="code">{{ document.poNumber }}</dd>
          </div>
          <div>
            <dt>過帳人員</dt>
            <dd>
              {{ document.postedByName ?? '—'
              }}<span class="secondary date">{{ formatDate(document.postedAt) }}</span>
            </dd>
          </div>
        </dl>

        <section aria-labelledby="related-lines-title" class="document-lines">
          <div class="section-heading">
            <h3 id="related-lines-title">{{ isSalesOrder ? '訂單明細' : '驗收明細' }}</h3>
            <span v-if="sourceLine" class="source-hint"
              ><AppIcon name="link" :size="15" />採購來源 #{{ sourceLine.lineNo }}</span
            >
            <span class="line-count">共 {{ lines.length }} 筆</span>
          </div>
          <p v-if="isSalesOrder && target.lineNo && !sourceLine" class="source-missing">
            <AppIcon name="info" :size="16" />找不到來源 #{{
              target.lineNo
            }}，以下顯示目前的訂單明細。
          </p>
          <div
            v-if="lines.length"
            class="preview-table-wrap"
            tabindex="0"
            role="region"
            :aria-label="`${isSalesOrder ? '訂單' : '驗收'}明細，可水平捲動`"
          >
            <table v-if="isSalesOrder" class="table preview-table">
              <thead>
                <tr>
                  <th scope="col" class="line-no">#</th>
                  <th scope="col" class="item-cell">客戶料號・商品</th>
                  <th scope="col" class="quantity">訂購數量</th>
                  <th scope="col" class="quantity">基準數量</th>
                  <th scope="col">交期</th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="line in lines"
                  :key="line.id"
                  :class="{ 'source-row': line === sourceLine }"
                  :data-source-line="line === sourceLine ? 'true' : undefined"
                >
                  <td class="line-no">
                    <span class="code">{{ line.lineNo }}</span
                    ><span v-if="line === sourceLine" class="source-label">來源</span>
                  </td>
                  <td class="item-cell">
                    <span class="code">{{ line.customerItemCode }}</span
                    ><span class="secondary">{{ line.itemCode }} · {{ line.itemName }}</span>
                  </td>
                  <td class="quantity">
                    <span class="numeric">{{ formatFactor(line.quantity) }}</span
                    ><span class="unit">{{ unitLabel(units, line.unit) }}</span>
                  </td>
                  <td class="quantity">
                    <span class="numeric">{{ formatFactor(line.baseQty) }}</span
                    ><span class="unit">{{ unitLabel(units, line.baseUnit) }}</span>
                  </td>
                  <td class="date">
                    {{
                      formatDate(
                        line.deliveryDate ??
                          line.requestedDeliveryDate ??
                          document.requestedDeliveryDate,
                      )
                    }}
                  </td>
                </tr>
              </tbody>
            </table>
            <table v-else class="table preview-table">
              <thead>
                <tr>
                  <th scope="col" class="line-no">#</th>
                  <th scope="col" class="item-cell">商品</th>
                  <th scope="col">單位</th>
                  <th scope="col" class="quantity">實收</th>
                  <th scope="col" class="quantity">合格</th>
                  <th scope="col" class="quantity">損壞</th>
                  <th scope="col" class="quantity">規格不符</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="line in lines" :key="line.id">
                  <td class="code line-no">{{ line.lineNo }}</td>
                  <td class="item-cell">
                    <span class="code">{{ line.itemCode }}</span
                    ><span class="secondary">{{ line.itemName }}</span>
                  </td>
                  <td>{{ unitLabel(units, line.unit) }}</td>
                  <td class="quantity numeric">{{ formatFactor(line.receivedQuantity) }}</td>
                  <td class="quantity numeric">{{ formatFactor(line.acceptedQuantity) }}</td>
                  <td
                    class="quantity numeric"
                    :class="Number(line.damagedQuantity) > 0 ? 'quantity-danger' : 'quantity-muted'"
                  >
                    {{ formatFactor(line.damagedQuantity) }}
                  </td>
                  <td
                    class="quantity numeric"
                    :class="
                      Number(line.nonconformingQuantity) > 0 ? 'quantity-danger' : 'quantity-muted'
                    "
                  >
                    {{ formatFactor(line.nonconformingQuantity) }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="empty-lines">此單據目前沒有明細。</p>
          <p v-if="!isSalesOrder && lines.length" class="quantity-note">
            <AppIcon name="info" :size="15" />數量以採購單位顯示，僅合格數量入庫。
          </p>
        </section>

        <section
          v-if="exceptions.length"
          class="document-note"
          aria-labelledby="receipt-exceptions-title"
        >
          <h3 id="receipt-exceptions-title">驗收異常原因</h3>
          <p v-for="line in exceptions" :key="line.id">
            <span class="code">#{{ line.lineNo }}</span> {{ line.exceptionReason }}
          </p>
        </section>
        <section
          v-if="isSalesOrder && document.remark"
          class="document-note"
          aria-labelledby="sales-preview-note-title"
        >
          <h3 id="sales-preview-note-title">備註</h3>
          <p>{{ document.remark }}</p>
        </section>
      </template>
    </div>

    <template #footer>
      <el-button @click="visible = false">關閉預覽</el-button>
      <RouterLink
        v-if="document && canView && !error"
        :to="fullRoute"
        class="full-document-link"
        @click="visible = false"
        >開啟完整單據<AppIcon name="chevronRight" :size="16"
      /></RouterLink>
    </template>
  </el-drawer>
</template>

<style scoped>
.title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.document-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 14px;
  margin-bottom: 14px;
}

.document-number {
  font-family: var(--font-mono);
  font-size: 20px;
  font-weight: 700;
  color: var(--ink);
}

/* 載入中、沒有權限、找不到 */
.preview-state {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 48px 16px;
  text-align: center;
  color: var(--ink-3);
}

.preview-state strong {
  color: var(--ink);
}

/* 單據的重點欄位：兩欄排列，欄位名在左 */
.document-facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 28px;
  margin: 0 0 18px;
  padding: 14px 16px;
  border-radius: var(--r-md);
  background: var(--subtle);
}

.document-facts > div {
  display: grid;
  grid-template-columns: 72px minmax(0, 1fr);
  align-items: baseline;
  gap: 12px;
}

.document-facts dt {
  font-size: 12px;
  color: var(--ink-3);
}

.document-facts dd {
  margin: 0;
  font-size: 14px;
  color: var(--ink);
  overflow-wrap: anywhere;
}

.code,
.date,
.numeric {
  font-family: var(--font-mono);
  font-size: 13.5px;
}

.secondary {
  margin-left: 8px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.section-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  margin-bottom: 8px;
}

.section-heading h3 {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.source-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: var(--r-xs);
  background: var(--accent-soft);
  font-size: 12.5px;
  font-weight: 600;
  color: var(--accent);
}

.line-count {
  margin-left: auto;
  font-size: 12.5px;
  color: var(--ink-3);
}

.source-missing,
.quantity-note {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 8px 0;
  font-size: 12.5px;
  color: var(--ink-3);
}

.preview-table-wrap {
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  overflow-x: auto;
}

.preview-table {
  min-width: 620px;
}

.preview-table th {
  font-family: var(--font-sans);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: var(--ink-2);
}

.preview-table td {
  font-size: 14px;
}

.preview-table .line-no {
  width: 72px;
  white-space: nowrap;
}

.preview-table .quantity {
  text-align: right;
  white-space: nowrap;
}

/* 商品：上面料號、下面品名 */
.item-cell .secondary {
  display: block;
  margin: 2px 0 0;
}

.unit {
  margin-left: 4px;
  color: var(--ink-3);
}

/* 採購來源的那一行：淡底色加「來源」標籤 */
.preview-table tr.source-row td {
  background: var(--accent-soft);
}

.source-label {
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: var(--r-xs);
  background: var(--accent);
  font-size: 11px;
  font-weight: 600;
  color: #fff;
}

.quantity-danger {
  font-weight: 700;
  color: var(--danger);
}

.quantity-muted {
  color: var(--ink-muted);
}

.empty-lines {
  padding: 32px 16px;
  text-align: center;
  color: var(--ink-3);
}

/* 驗收異常原因、訂單備註 */
.document-note {
  margin-top: 16px;
  padding: 12px 16px;
  border-radius: var(--r-md);
  background: var(--subtle);
  font-size: 13.5px;
  line-height: 1.6;
  color: var(--ink);
}

.document-note h3 {
  margin-bottom: 4px;
  font-size: 13px;
  font-weight: 700;
  color: var(--ink-2);
}

.document-note p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.full-document-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 7px 14px;
  border-radius: var(--r-md);
  background: var(--accent-strong);
  font-size: 13px;
  font-weight: 600;
  color: #fff;
  text-decoration: none;
}

.full-document-link:hover {
  background: var(--brand-navy-2);
}

@media (max-width: 640px) {
  .document-facts {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
