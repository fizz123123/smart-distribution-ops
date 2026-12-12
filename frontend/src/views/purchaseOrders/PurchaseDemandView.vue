<script setup>
import { computed, onMounted, reactive, ref, shallowRef } from 'vue'
import { RouterLink, useRouter } from 'vue-router'

import { fetchCompanyItems } from '@/api/companyItems'
import { fetchSalesOrderShortages } from '@/api/salesOrders'
import { fetchSuppliers } from '@/api/suppliers'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import PurchaseDemandTransferDialog from '@/components/purchaseOrders/PurchaseDemandTransferDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { formatDate, todayDate } from '@/utils/format'

// 採購需求（採購管理的子頁）：已核准銷售訂單中尚待規劃的明細（GET /sales-orders/shortages）。
// 採購勾選後可以調整本次數量與供應商，按右上的「轉採購單」：依供應商分組，
// 已有草稿或已退回採購單的供應商可以選擇加入那一張，其他開新的（見 PurchaseDemandTransferDialog）。
// 草稿之後在採購單補資料、送審。數量都是庫存基準單位，前端不換算、不加總。
// 文件沒有這一頁的畫面編號，歸在 PUR-01「查看採購規劃」；只有建立採購單權限的人能勾選與建立。
const authStore = useAuthStore()
const router = useRouter()
const canCreate = computed(() => authStore.hasPermission('PO_CREATE'))
const today = todayDate()

// ---- 篩選：料號、偏好供應商（後端的篩選參數） ----
const filters = reactive({ companyItemId: null, preferredSupplierId: null })
const { data: itemPage } = useAsync(() =>
  fetchCompanyItems({ status: 'ACTIVE', page: 0, size: 100 }),
)
const { data: supplierPage } = useAsync(() =>
  fetchSuppliers({ status: 'ACTIVE', page: 0, size: 100 }),
)
const { data: units } = useAsync(fetchUnits)
const items = computed(() => itemPage.value?.content ?? [])
const suppliers = computed(() => supplierPage.value?.content ?? [])

// ---- 清單 ----
const rows = shallowRef([])
const isLoading = ref(true)
const loadError = ref('')

async function load() {
  isLoading.value = true
  loadError.value = ''
  try {
    rows.value = await fetchSalesOrderShortages({
      companyItemId: filters.companyItemId ?? undefined,
      preferredSupplierId: filters.preferredSupplierId ?? undefined,
    })
    // 篩選後不在清單裡的勾選一併取消
    const ids = new Set(rows.value.map((r) => r.salesOrderLineId))
    for (const id of Object.keys(picked)) if (!ids.has(Number(id))) delete picked[id]
  } catch (e) {
    loadError.value = e.message
  } finally {
    isLoading.value = false
  }
}

// ---- 勾選：每一筆記本次數量與供應商；預設尚待規劃全部數量、偏好供應商 ----
const picked = reactive({}) // salesOrderLineId → { quantity, supplierId }

function toggle(row, value) {
  if (value) {
    picked[row.salesOrderLineId] = {
      quantity: Number(row.unplannedQty),
      supplierId: row.preferredSupplierId,
    }
  } else {
    delete picked[row.salesOrderLineId]
  }
}

const pickedRows = computed(() => rows.value.filter((r) => picked[r.salesOrderLineId]))
const allPicked = computed(
  () => rows.value.length > 0 && pickedRows.value.length === rows.value.length,
)
function toggleAll(value) {
  for (const row of rows.value) toggle(row, value)
}

// ---- 轉採購單：依供應商分組後交給轉採購單對話框（選加入現有草稿或開新的） ----
const transferDialog = ref(null)
const isSubmitting = ref(false) // 查可加入的採購單、或直接建立草稿時
const submitError = ref('')
const results = shallowRef([]) // 這次的結果，有值時跳出完成對話框

// 批次建立草稿一次最多 100 行（後端 CreateBatchDraftsRequest）
const BATCH_MAX_LINES = 100

async function transfer() {
  submitError.value = ''
  if (pickedRows.value.length > BATCH_MAX_LINES) {
    submitError.value = `單次最多可轉 ${BATCH_MAX_LINES} 行，目前已勾選 ${pickedRows.value.length} 行，請分批處理。`
    return
  }
  // 沒有偏好供應商、也沒選供應商的，送出前先提醒
  const missing = pickedRows.value.filter((r) => !picked[r.salesOrderLineId].supplierId)
  if (missing.length) {
    submitError.value = `請為 ${missing
      .map((r) => `${r.soNumber} #${r.lineNo}（${r.itemCode}）`)
      .join('、')} 選擇供應商。`
    return
  }
  const bySupplier = new Map()
  for (const r of pickedRows.value) {
    const { supplierId, quantity } = picked[r.salesOrderLineId]
    if (!bySupplier.has(supplierId)) {
      const s = suppliers.value.find((x) => x.id === supplierId)
      bySupplier.set(supplierId, {
        supplierId,
        supplierLabel: s ? `${s.supplierCode} ${s.name}` : r.preferredSupplierName,
        lines: [],
      })
    }
    bySupplier.get(supplierId).lines.push({ row: r, quantity })
  }
  isSubmitting.value = true
  try {
    await transferDialog.value.start([...bySupplier.values()])
  } finally {
    isSubmitting.value = false
  }
}

// 對話框送出完成：成功的缺料會從清單消失（重新查），失敗的保留勾選，可以再轉一次
async function onTransferred(next) {
  results.value = next
  await load()
}

const failedResults = computed(() => results.value.filter((r) => r.error))
const okResults = computed(() => results.value.filter((r) => !r.error))

// 完成對話框的「前往採購單」：到採購單清單
function goToDrafts() {
  results.value = []
  router.push({ name: 'purchaseOrders' })
}

const qtyText = (qty, unit) => `${formatFactor(qty)} ${unitLabel(units.value, unit)}`
const isOverdue = (row) => Boolean(row.deliveryDate) && row.deliveryDate < today

onMounted(load)
</script>

<template>
  <div class="page static">
    <header class="page-head">
      <div>
        <h1>採購需求</h1>
      </div>
    </header>

    <section class="card list-card" aria-label="採購需求">
      <div class="filter-bar">
        <label class="field" for="demand-item">
          <span>料號</span>
          <el-select
            id="demand-item"
            v-model="filters.companyItemId"
            filterable
            clearable
            placeholder="全部料號"
            class="filter-select"
            @change="load"
          >
            <el-option
              v-for="i in items"
              :key="i.id"
              :label="`${i.itemCode} ${i.name}`"
              :value="i.id"
            />
          </el-select>
        </label>
        <label class="field" for="demand-supplier">
          <span>偏好供應商</span>
          <el-select
            id="demand-supplier"
            v-model="filters.preferredSupplierId"
            filterable
            clearable
            placeholder="全部供應商"
            class="filter-select"
            @change="load"
          >
            <el-option
              v-for="s in suppliers"
              :key="s.id"
              :label="`${s.supplierCode} ${s.name}`"
              :value="s.id"
            />
          </el-select>
        </label>
        <!-- 轉採購單：放在右上，樣式同清單頁的「新增採購單」，圖示同銷售訂單詳情的「轉採購單」 -->
        <button
          v-if="canCreate"
          type="button"
          class="btn btn-primary transfer"
          :disabled="!pickedRows.length || isSubmitting"
          @click="transfer"
        >
          <span class="lead">
            <AppIcon
              :name="isSubmitting ? 'refresh' : 'cart'"
              :size="16"
              :class="{ spin: isSubmitting }"
            />轉採購單
          </span>
        </button>
      </div>

      <p v-if="submitError" class="submit-error" role="alert">
        {{ submitError
        }}<span v-if="/第 \d+ 行/.test(submitError)">（「第 N 行」指勾選清單中的第 N 筆）</span>
      </p>

      <div class="table-scroll">
        <p v-if="isLoading" class="state loading-hint" role="status">載入中…</p>
        <div v-else-if="loadError" class="state error" role="alert">
          <p>{{ loadError }}</p>
          <button type="button" class="btn" @click="load">重新載入</button>
        </div>
        <p v-else-if="!rows.length" class="state">目前沒有尚待規劃的訂單明細。</p>
        <table v-else class="table demand-table">
          <caption class="sr-only">
            尚待規劃的訂單明細
          </caption>
          <thead>
            <tr>
              <th v-if="canCreate" scope="col" class="check">
                <el-checkbox
                  :model-value="allPicked"
                  :indeterminate="pickedRows.length > 0 && !allPicked"
                  aria-label="全選"
                  :disabled="isSubmitting"
                  @update:model-value="toggleAll"
                />
              </th>
              <th scope="col">銷售訂單</th>
              <th scope="col">客戶</th>
              <th scope="col">料號</th>
              <th scope="col" class="num">尚待規劃</th>
              <th scope="col" class="date-col">交期</th>
              <th scope="col" class="end">偏好供應商</th>
              <template v-if="canCreate">
                <th scope="col" class="qty-col">本次採購數量</th>
                <th scope="col" class="supplier-col">供應商</th>
              </template>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="r in rows"
              :key="r.salesOrderLineId"
              :class="{ picked: picked[r.salesOrderLineId] }"
            >
              <td v-if="canCreate" class="check">
                <el-checkbox
                  :model-value="Boolean(picked[r.salesOrderLineId])"
                  :aria-label="`勾選 ${r.soNumber} 第 ${r.lineNo} 行`"
                  :disabled="isSubmitting"
                  @update:model-value="toggle(r, $event)"
                />
              </td>
              <td>
                <RouterLink
                  :to="{ name: 'salesOrderDetail', params: { id: r.salesOrderId } }"
                  class="mono doc"
                >
                  {{ r.soNumber }}
                </RouterLink>
                <span class="mono line-no">#{{ r.lineNo }}</span>
              </td>
              <td>
                {{ r.customerName }}
                <span class="sub mono">{{ r.customerCode }}</span>
              </td>
              <td>
                <span class="mono">{{ r.itemCode }}</span>
                <span class="sub">{{ r.itemName }}</span>
              </td>
              <td class="num mono">{{ qtyText(r.unplannedQty, r.baseUnit) }}</td>
              <td class="mono date-col" :class="{ overdue: isOverdue(r) }">
                {{ formatDate(r.deliveryDate) }}
              </td>
              <td class="end">
                <template v-if="r.preferredSupplierId">
                  {{ r.preferredSupplierName }}
                  <span class="sub mono">{{ r.preferredSupplierCode }}</span>
                </template>
                <span v-else class="muted">未設定</span>
              </td>
              <template v-if="canCreate">
                <td class="qty-col">
                  <el-input-number
                    v-if="picked[r.salesOrderLineId]"
                    v-model="picked[r.salesOrderLineId].quantity"
                    :min="0.001"
                    :max="Number(r.unplannedQty)"
                    :precision="3"
                    :step="1"
                    :disabled="isSubmitting"
                    :aria-label="`${r.soNumber} 第 ${r.lineNo} 行本次採購數量`"
                  />
                  <span v-else class="muted">—</span>
                </td>
                <td class="supplier-col">
                  <el-select
                    v-if="picked[r.salesOrderLineId]"
                    v-model="picked[r.salesOrderLineId].supplierId"
                    filterable
                    placeholder="請選擇供應商"
                    :disabled="isSubmitting"
                    :aria-label="`${r.soNumber} 第 ${r.lineNo} 行的供應商`"
                  >
                    <el-option
                      v-for="s in suppliers"
                      :key="s.id"
                      :label="`${s.supplierCode} ${s.name}`"
                      :value="s.id"
                    />
                  </el-select>
                  <span v-else class="muted">—</span>
                </td>
              </template>
            </tr>
          </tbody>
        </table>
      </div>

      <footer class="list-foot">
        <span>
          共 {{ rows.length }} 筆<template v-if="canCreate"
            >，已勾選 {{ pickedRows.length }} 筆</template
          >
        </span>
      </footer>
    </section>
    <!-- 轉採購單：已有草稿的供應商可以選加入或開新的 -->
    <PurchaseDemandTransferDialog ref="transferDialog" :units="units ?? []" @done="onTransferred" />

    <!-- 轉採購單完成：列出新建或加入的採購單，點進去補資料、送審；有失敗的一併列出原因 -->
    <el-dialog
      :model-value="results.length > 0"
      :title="failedResults.length ? '轉採購單部分未完成' : '已轉為採購單'"
      width="min(600px, 92vw)"
      append-to-body
      @update:model-value="!$event && (results = [])"
    >
      <p v-if="okResults.length" class="created-lead">請至採購單補填單價與預計到貨日後送審。</p>
      <table v-if="okResults.length" class="table created-table">
        <caption class="sr-only">
          本次轉成的採購單
        </caption>
        <thead>
          <tr>
            <th scope="col">採購單</th>
            <th scope="col">供應商</th>
            <th scope="col">結果</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in okResults" :key="r.po.id">
            <td>
              <RouterLink
                :to="{ name: 'purchaseOrderDetail', params: { id: r.po.id } }"
                class="mono doc"
              >
                {{ r.po.poNumber }}
              </RouterLink>
            </td>
            <td>{{ r.po.supplier?.name }}</td>
            <td>{{ r.kind === 'new' ? `新開立，${r.count} 行` : `加入 ${r.count} 行` }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="failedResults.length" class="failed" role="alert">
        <p v-for="(r, i) in failedResults" :key="i">
          <strong>{{
            r.kind === 'new' ? `新開立（${r.suppliers.join('、')}）` : `加入 ${r.po?.poNumber}`
          }}</strong
          >：{{ r.error }}
        </p>
        <p class="failed-note">未完成的缺料仍保留於採購需求清單，可再次轉採購單。</p>
      </div>
      <template #footer>
        <el-button @click="results = []">關閉</el-button>
        <el-button v-if="okResults.length" type="primary" @click="goToDrafts">前往採購單</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 和其他清單頁一樣：卡片撐滿畫面高度（100vh 扣掉版面上下各 14px 的邊界） */
.page {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
  min-height: calc(100vh - 28px);
  padding-top: 2px;
}

.page-head {
  display: flex;
  align-items: flex-end; /* 標題和詳情頁的標題（客戶名稱、單號）同一個高度 */
  justify-content: space-between;
  gap: 16px;
  min-height: calc(var(--bar-h) + var(--title-space)); /* 上面留和詳情頁「頁面位置」一樣的高度 */
  margin-bottom: var(--head-gap);
  padding: 0 var(--tools-w) 0 4px;
}

.page-head h1 {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: var(--accent-strong);
}

/* 轉採購單完成的對話框 */
.created-lead {
  margin-bottom: 12px;
  font-size: 15px;
  line-height: 1.7;
  color: var(--ink-2);
}

.created-table td {
  font-size: 15px;
}

.failed {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  font-size: 14.5px;
  line-height: 1.7;
  color: var(--danger);
}

.failed-note {
  margin-top: 4px;
  color: var(--ink-2);
}

/* 清單卡片 */
.list-card {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
}

/* 上方一列：篩選在左，「轉採購單」在右 */
.filter-bar {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 16px;
  min-height: 51px;
  padding: 8px 16px 8px 20px;
  border-bottom: 1px solid var(--line);
}

.transfer {
  flex: none;
  min-width: 0;
  justify-content: center;
  margin-left: auto;
}

.transfer:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.btn .lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.spin {
  animation: spin 1.2s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* 篩選：樣式同清單頁的「排序」；畫面變窄（例如瀏覽器放大到 110%）時下拉框先縮短，按鈕不會被擠到第二行 */
.field {
  display: flex;
  flex: 0 1 280px;
  align-items: center;
  gap: 8px;
  min-width: 0;
  font-size: 14px;
  white-space: nowrap;
  color: var(--ink-3);
}

.filter-select {
  flex: 1;
  min-width: 120px;
}

.submit-error {
  padding: 10px 20px;
  background: var(--danger-soft);
  font-size: 14px;
  font-weight: 600;
  color: var(--danger);
}

.table-scroll {
  flex: 1;
  overflow-x: auto;
}

/* 畫面夠大時整頁固定高度：只有表格在卡片裡捲動，欄位標題釘在上面、筆數列固定在卡片底部（同清單頁） */
@media (min-width: 901px) and (min-height: 600px) {
  .page {
    height: calc(100vh - 28px);
  }

  .list-card {
    min-height: 0;
  }

  .table-scroll {
    min-height: 0;
    overflow: auto;
  }

  .demand-table thead th {
    position: sticky;
    top: 0;
    z-index: 1;
    background: var(--subtle);
  }
}

.demand-table {
  min-width: 1100px;
}

/* 表格字級同清單頁：欄位名稱一般字體 14px 加粗，內文 15px */
.demand-table th {
  padding-block: 11px;
  border-bottom-color: var(--line);
  font-family: var(--font-sans);
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: var(--ink-2);
}

.demand-table td {
  padding-block: 10px;
  border-bottom: 1px solid var(--line);
  font-size: 15px;
  line-height: 1.5;
}

/* 訂單號、客戶、料號、供應商的文字不換行：畫面變窄（例如放大到 110%）時表格改成左右捲動，名稱保持一行 */
.demand-table td,
.demand-table td .sub {
  white-space: nowrap;
}

/* 最後一列（包含只有一筆資料時）下面也畫線，和下方的空白分開（同清單頁） */
.demand-table tbody tr:last-child td {
  border-bottom: 1px solid var(--line);
}

.demand-table td.mono,
.demand-table td.num {
  font-size: 14.5px;
  font-weight: 500;
}

.check {
  width: 44px;
}

/* 本次採購數量：左邊減、右邊加，中間是數字 */
.qty-col {
  width: 200px;
}

.qty-col .el-input-number {
  width: 100%;
}

.supplier-col {
  width: 240px;
}

.supplier-col .el-select {
  width: 100%;
}

.num {
  text-align: right;
}

/* 交期、偏好供應商靠右（同清單頁）；本次採購數量、供應商是輸入欄，維持靠左 */
.date-col,
.end {
  text-align: right;
}

.doc {
  font-weight: 600;
  color: var(--accent);
}

/* 訂單號後面的明細行號：SO-000128 #5 */
.line-no {
  margin-left: 6px;
  color: var(--ink-2);
}

.sub {
  display: block;
  font-size: 13.5px;
  color: var(--ink-3);
}

.muted {
  color: var(--ink-3);
}

.overdue {
  font-weight: 600;
  color: var(--danger);
}

.demand-table tr.picked td {
  background: var(--accent-soft);
}

.state {
  padding: 32px 20px;
  font-size: 15px;
  text-align: center;
  color: var(--ink-3);
}

.state.error p {
  margin-bottom: 8px;
  color: var(--danger);
}

/* 底部筆數列：同清單頁不分頁時的筆數列 */
.list-foot {
  display: flex;
  flex: none;
  align-items: center;
  min-height: 57px;
  padding: 12px 20px;
  border-top: 1px solid var(--line);
  font-size: 14px;
  color: var(--ink-2);
}
</style>
