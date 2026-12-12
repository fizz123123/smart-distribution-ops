<script setup>
import { computed, ref, shallowRef } from 'vue'

import { fetchCompanyItems } from '@/api/companyItems'
import {
  createPurchaseOrder,
  fetchLastPurchasePrice,
  fetchPurchaseOrder,
  fetchPurchaseOrders,
  updatePurchaseOrder,
} from '@/api/purchaseOrders'
import { fetchSuppliers } from '@/api/suppliers'
import StatusTag from '@/components/StatusTag.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { purchaseLinesForUpdate } from '@/config/purchaseOrders'
import { formatDate } from '@/utils/format'

// 訂單缺料轉採購單（SAL-02「轉 PO」）。父元件用 ref 呼叫 open()，建立或加入草稿後收到 saved 事件。
// 文件 D-062：轉 PO 只是把缺料預填成採購單，沒有專用 API；這裡直接存成草稿，採購再到採購單補資料送審。
// 一張採購單只有一個供應商（D-003）：一次轉一家，沒勾的缺料留在「尚待規劃」，可以再轉給別家。
// 同一家供應商已有草稿或已退回的採購單時，可以加進那一張（D-003：可整合多張訂單）。
// 數量用尚待規劃的全部數量（庫存基準單位，後端給的就是基準單位，不換算）；單價帶入最近一次核准單價（D-002）。
const props = defineProps({
  order: { type: Object, default: null }, // 訂單詳情
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['saved'])

const isOpen = ref(false)
const step = ref('pick') // pick 選供應商與商品、target 開新的或加入草稿
const supplierId = ref(null)
const checked = ref([]) // 勾選的訂單明細 id
const targetId = ref(0) // 0＝開新的採購單
const isLoading = ref(false)
const isSubmitting = ref(false)
const error = shallowRef(null)

const suppliers = shallowRef([])
const items = shallowRef([])
const candidates = shallowRef([]) // 選定供應商的草稿與已退回採購單（後端依供應商、狀態查）
const isLoadingCandidates = ref(false)
const candidateDetails = shallowRef({}) // 這家供應商可加入的採購單詳情

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

// 還有尚待規劃的訂單明細
const shortLines = computed(() =>
  (props.order?.lines ?? [])
    .filter((l) => Number(l.supply?.unplannedQty) > 0)
    .map((l) => ({
      salesOrderLineId: l.id,
      lineNo: l.lineNo,
      companyItemId: l.companyItemId,
      itemCode: l.itemCode,
      itemName: l.itemName,
      unplannedQty: l.supply.unplannedQty,
      baseUnit: l.baseUnit,
    })),
)

const preferredOf = (companyItemId) =>
  items.value.find((i) => i.id === companyItemId)?.preferredSupplierId ?? null

// 偏好供應商排最上面並加標籤
const supplierOptions = computed(() =>
  suppliers.value
    .map((s) => ({
      id: s.id,
      label: `${s.supplierCode} ${s.name}`,
      preferred: shortLines.value.filter((l) => preferredOf(l.companyItemId) === s.id).length,
    }))
    .sort((a, b) => b.preferred - a.preferred),
)

const canNext = computed(
  () => supplierId.value && checked.value.length > 0 && !isLoadingCandidates.value,
)

async function openDialog() {
  step.value = 'pick'
  supplierId.value = null
  checked.value = []
  targetId.value = 0
  error.value = null
  candidates.value = []
  candidateDetails.value = {}
  isOpen.value = true
  isLoading.value = true
  try {
    const [supplierPage, itemPage] = await Promise.all([
      fetchSuppliers({ status: 'ACTIVE', page: 0, size: 100 }),
      fetchCompanyItems({ status: 'ACTIVE', page: 0, size: 100 }),
    ])
    suppliers.value = supplierPage.content
    items.value = itemPage.content
  } catch (e) {
    error.value = e
  } finally {
    isLoading.value = false
  }
}

// 選供應商：偏好供應商是它的商品自動勾選；再向後端查這家供應商可以加入的草稿與已退回採購單
async function changeSupplier(id) {
  supplierId.value = id
  checked.value = shortLines.value
    .filter((l) => preferredOf(l.companyItemId) === id)
    .map((l) => l.salesOrderLineId)
  targetId.value = 0
  candidates.value = []
  isLoadingCandidates.value = true
  error.value = null
  try {
    const pages = await Promise.all(
      ['DRAFT', 'RETURNED'].map((status) =>
        fetchPurchaseOrders({ supplierId: id, status, page: 0, size: 100 }),
      ),
    )
    // 查詢期間又換了供應商：用最後選的那家
    if (supplierId.value === id) candidates.value = pages.flatMap((p) => p.content)
  } catch (e) {
    error.value = e
  } finally {
    if (supplierId.value === id) isLoadingCandidates.value = false
  }
}

function toggle(id, value) {
  checked.value = value ? [...checked.value, id] : checked.value.filter((c) => c !== id)
}

// 有可加入的採購單才走第二步，並查出它們原本的明細
async function next() {
  if (!candidates.value.length) {
    await save()
    return
  }
  isLoading.value = true
  error.value = null
  try {
    const details = await Promise.all(candidates.value.map((po) => fetchPurchaseOrder(po.id)))
    candidateDetails.value = Object.fromEntries(details.map((d) => [d.id, d]))
    step.value = 'target'
  } catch (e) {
    error.value = e
  } finally {
    isLoading.value = false
  }
}

// 勾選的缺料變成採購單明細；單價查最近一次核准單價，查不到就空著
async function newLines() {
  const picked = shortLines.value.filter((l) => checked.value.includes(l.salesOrderLineId))
  return Promise.all(
    picked.map(async (l) => {
      const price = await fetchLastPurchasePrice({
        supplierId: supplierId.value,
        companyItemId: l.companyItemId,
        unit: l.baseUnit,
      }).catch(() => null)
      return {
        companyItemId: l.companyItemId,
        salesOrderLineId: l.salesOrderLineId,
        quantity: Number(l.unplannedQty),
        unit: l.baseUnit,
        unitPriceExcludingTax: price == null ? null : Number(price),
      }
    }),
  )
}

// 加入草稿：修改是整份取代，所以原本的明細也要一起送（purchaseLinesForUpdate）

async function save() {
  isSubmitting.value = true
  error.value = null
  try {
    const lines = await newLines()
    const target = targetId.value ? candidateDetails.value[targetId.value] : null
    const saved = target
      ? await updatePurchaseOrder(target.id, {
          supplierId: target.supplier.id,
          expectedArrivalDate: target.expectedArrivalDate,
          remark: target.remark,
          lines: [...purchaseLinesForUpdate(target), ...lines],
          version: target.version,
        })
      : await createPurchaseOrder({
          supplierId: supplierId.value,
          expectedArrivalDate: null,
          remark: null,
          lines,
        })
    isOpen.value = false
    emit('saved', saved, { added: !!target })
  } catch (e) {
    error.value = e
  } finally {
    isSubmitting.value = false
  }
}

const qtyText = (qty, unit) => `${formatFactor(qty)} ${unitLabel(props.units, unit)}`

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog
    v-model="open"
    width="720px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        轉採購單 <span class="mono code">{{ order?.soNumber }}</span>
      </h2>
      <p class="lead">
        {{
          step === 'pick'
            ? '每張採購單僅限一家供應商。未勾選的缺料將保留在「尚待規劃」，可另行轉給其他供應商。'
            : '此供應商已有可修改的採購單，可將缺料加入既有採購單，或開立新採購單。'
        }}
      </p>
    </template>

    <p v-if="isLoading && step === 'pick' && !suppliers.length" class="state loading-hint">
      載入中…
    </p>

    <!-- 第一步：選供應商、勾要轉的缺料 -->
    <div v-else-if="step === 'pick'" class="body">
      <label class="field-label" for="transfer-supplier">供應商</label>
      <el-select
        id="transfer-supplier"
        :model-value="supplierId"
        filterable
        placeholder="搜尋供應商編號或名稱"
        style="width: 100%"
        :disabled="isSubmitting"
        @update:model-value="changeSupplier"
      >
        <el-option v-for="s in supplierOptions" :key="s.id" :label="s.label" :value="s.id">
          <span>{{ s.label }}</span>
          <span v-if="s.preferred" class="preferred-tag">
            偏好供應商{{ s.preferred > 1 ? `・${s.preferred} 項` : '' }}
          </span>
        </el-option>
      </el-select>
      <p class="help">偏好供應商為此供應商的商品將自動勾選，其餘可自行勾選。</p>

      <div class="table-wrap">
        <table class="table pick-table">
          <caption class="sr-only">
            此訂單目前沒有尚待規劃的缺料
          </caption>
          <thead>
            <tr>
              <th scope="col" class="check"><span class="sr-only">選取</span></th>
              <th scope="col">#</th>
              <th scope="col">商品</th>
              <th scope="col" class="num">尚待規劃</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="l in shortLines" :key="l.salesOrderLineId">
              <td class="check">
                <el-checkbox
                  :model-value="checked.includes(l.salesOrderLineId)"
                  :disabled="!supplierId || isSubmitting"
                  :aria-label="`轉第 ${l.lineNo} 行 ${l.itemCode}`"
                  @update:model-value="toggle(l.salesOrderLineId, $event)"
                />
              </td>
              <td class="mono">{{ l.lineNo }}</td>
              <td>
                {{ l.itemName }}
                <span class="mono sub">{{ l.itemCode }}</span>
              </td>
              <td class="num mono">{{ qtyText(l.unplannedQty, l.baseUnit) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="help">
        數量為尚待規劃的全部數量（庫存基準單位）；如需減少數量，請於建立草稿後至採購單修改。
      </p>
    </div>

    <!-- 第二步：開新的，或加入這家供應商的草稿 -->
    <div v-else class="body">
      <el-radio-group v-model="targetId" class="targets">
        <div v-for="po in candidates" :key="po.id" class="target">
          <el-radio :value="po.id">
            加入 <span class="mono po-number">{{ po.poNumber }}</span>
            <StatusTag map="po" :code="po.status" />
            <span class="sub">{{ po.createdByName }}・{{ formatDate(po.createdAt) }} 建立</span>
          </el-radio>
          <ul v-if="candidateDetails[po.id]" class="existing">
            <li v-for="l in candidateDetails[po.id].lines" :key="l.id">
              <span class="mono">{{ l.itemCode }}</span> {{ qtyText(l.quantity, l.unit) }}
              <span class="sub">
                {{
                  l.source
                    ? `${l.source.salesOrderNumber} #${l.source.salesOrderLineNo}`
                    : '一般補庫'
                }}
              </span>
            </li>
            <li v-if="!candidateDetails[po.id].lines.length" class="sub">尚無明細</li>
          </ul>
        </div>
        <div class="target">
          <el-radio :value="0">開立新採購單</el-radio>
        </div>
      </el-radio-group>
    </div>

    <p v-if="error" class="error" role="alert">
      {{ error.message }}
    </p>

    <template #footer>
      <template v-if="step === 'pick'">
        <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
        <el-button
          type="primary"
          :loading="isSubmitting || isLoading"
          :disabled="!canNext"
          @click="next"
        >
          {{ candidates.length ? '下一步' : '建立草稿' }}
        </el-button>
      </template>
      <template v-else>
        <el-button text :disabled="isSubmitting" @click="step = 'pick'">上一步</el-button>
        <el-button type="primary" :loading="isSubmitting" @click="save">
          {{ targetId ? '加入草稿' : '建立草稿' }}
        </el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.code {
  margin-left: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.lead {
  margin-top: 6px;
  font-size: 14px;
  color: var(--ink-3);
}

.body {
  display: grid;
  gap: 8px;
}

.field-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}

.help {
  margin: 0;
  font-size: 14px;
  line-height: 1.4;
  color: var(--ink-3);
}

.preferred-tag {
  float: right;
  margin-left: 16px;
  padding: 0 8px;
  border-radius: var(--r-xs);
  background: var(--accent-soft);
  font-size: 12px;
  font-weight: 700;
  color: var(--accent-strong);
}

.table-wrap {
  margin-top: 8px;
}

.pick-table .check {
  width: 44px;
}

.sub {
  margin-left: 6px;
  font-size: 13px;
  color: var(--ink-3);
}

.num {
  text-align: right;
}

.targets {
  display: grid;
  gap: 12px;
  align-items: start;
}

.target {
  padding: 10px 14px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

.po-number {
  margin-right: 8px;
}

.existing {
  margin: 6px 0 0 24px;
  padding: 0;
  list-style: none;
  font-size: 14px;
  color: var(--ink-2);
}

.state {
  padding: 32px 14px;
  text-align: center;
  color: var(--ink-3);
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 14px;
  font-weight: 600;
}
</style>
