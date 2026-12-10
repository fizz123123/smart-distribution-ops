<script setup>
import { computed, ref, shallowRef } from 'vue'

import { postGoodsReceipt } from '@/api/goodsReceipts'
import AppIcon from '@/components/AppIcon.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { emptyReceiptLine, openLines } from '@/config/goodsReceipts'
import { formatDate, todayDate } from '@/utils/format'

// 驗收入庫對話框（WH-01，倉管）。父元件用 ref 呼叫 open(po)，po 是待收貨清單的一列；過帳成功後收到 posted 事件。
// 一次收一張採購單（後端一張收貨單只對應一張 PO）。收貨建立即過帳，之後不能修改或沖銷，
// 所以分兩步：先填寫，再把填的內容列出來確認一次才送出（12 號 §7.2）。
// 數量用採購單明細的單位。前端只檢查，不幫忙算或帶數字：
// 實收＝合格＋損壞＋規格不符、實收不超過未結、有異常要填原因；後端仍會再驗證一次。
const props = defineProps({
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['posted'])

// 每行要填的四個數量
const QTY_FIELDS = [
  { key: 'receivedQuantity', label: '實收' },
  { key: 'acceptedQuantity', label: '合格' },
  { key: 'damagedQuantity', label: '損壞' },
  { key: 'nonconformingQuantity', label: '規格不符' },
]

const isOpen = ref(false)
const po = shallowRef(null)
const receivedDate = ref('')
const rows = ref([])
const step = ref('edit')
const triedNext = ref(false)
const isSubmitting = ref(false)
const error = shallowRef(null)

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

const unitName = (row) => unitLabel(props.units, row.line.unit)
const decimalsOf = (row) => props.units.find((u) => u.code === row.line.unit)?.decimalPlaces ?? 0

const filled = (value) => Number(value) > 0
const hasException = (row) => filled(row.damagedQuantity) || filled(row.nonconformingQuantity)
// 比對加總時換成整數，避免小數相加的誤差（後端最多 3 位小數）
const scaled = (value) => Math.round(Number(value ?? 0) * 1000)

function rowError(row) {
  if (!filled(row.receivedQuantity)) {
    const started = filled(row.acceptedQuantity) || hasException(row) || row.exceptionReason.trim()
    return started ? '請填寫實收數量' : ''
  }
  if (Number(row.receivedQuantity) > Number(row.line.openQuantity)) {
    return `實收超過未結數量（未結 ${formatFactor(row.line.openQuantity)} ${unitName(row)}）`
  }
  if (row.acceptedQuantity == null) return '請填寫合格數量'
  const sum =
    scaled(row.acceptedQuantity) + scaled(row.damagedQuantity) + scaled(row.nonconformingQuantity)
  if (sum !== scaled(row.receivedQuantity)) return '合格、損壞、規格不符合計須等於實收數量'
  if (hasException(row) && !row.exceptionReason.trim()) return '有損壞或規格不符時，請填寫異常原因'
  return ''
}

const shownError = (row) => (row.touched || triedNext.value ? rowError(row) : '')
const picked = computed(() => rows.value.filter((row) => filled(row.receivedQuantity)))

const formError = computed(() => {
  if (!triedNext.value) return ''
  if (!receivedDate.value) return '請選擇到貨日'
  if (!picked.value.length) return '請至少填寫一行實收數量'
  return ''
})

function openDialog(value) {
  po.value = value
  receivedDate.value = todayDate()
  rows.value = openLines(value).map(emptyReceiptLine)
  step.value = 'edit'
  triedNext.value = false
  error.value = null
  isOpen.value = true
}

function goReview() {
  triedNext.value = true
  if (formError.value || rows.value.some(rowError)) return
  error.value = null
  step.value = 'review'
}

const payload = () => ({
  receivedDate: receivedDate.value,
  lines: picked.value.map((row) => ({
    purchaseOrderLineId: row.line.purchaseOrderLineId,
    receivedQuantity: Number(row.receivedQuantity),
    acceptedQuantity: Number(row.acceptedQuantity),
    damagedQuantity: Number(row.damagedQuantity ?? 0),
    nonconformingQuantity: Number(row.nonconformingQuantity ?? 0),
    exceptionReason: row.exceptionReason.trim() || null,
  })),
})

async function submit() {
  isSubmitting.value = true
  error.value = null
  try {
    const receipt = await postGoodsReceipt(po.value.id, payload())
    isOpen.value = false
    emit('posted', receipt, po.value)
  } catch (e) {
    error.value = e
  } finally {
    isSubmitting.value = false
  }
}

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog
    v-model="open"
    width="900px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">{{ step === 'edit' ? '驗收入庫' : '確認過帳收貨' }}</h2>
      <p v-if="step === 'edit'" class="lead">
        請僅填寫本次到貨明細的數量。合格、損壞、規格不符合計須等於實收數量，僅合格數量會入庫。
      </p>
      <p v-else class="lead">請確認以下內容。</p>
    </template>

    <template v-if="po">
      <dl class="facts">
        <div>
          <dt>PO 編號</dt>
          <dd class="mono">{{ po.poNumber }}</dd>
        </div>
        <div>
          <dt>供應商</dt>
          <dd>{{ po.supplierName ?? '—' }}</dd>
        </div>
        <div>
          <dt>到貨日</dt>
          <dd v-if="step === 'review'" class="mono">{{ formatDate(receivedDate) }}</dd>
          <dd v-else>
            <el-date-picker
              v-model="receivedDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="選擇到貨日"
              :clearable="false"
              :disabled="isSubmitting"
              aria-label="到貨日"
              class="date"
            />
          </dd>
        </div>
      </dl>

      <!-- 第一步：每行填寫實收、合格、損壞、規格不符 -->
      <div v-if="step === 'edit'" class="table-wrap">
        <table class="table entry">
          <caption class="sr-only">
            填寫每一行的收貨數量
          </caption>
          <thead>
            <tr>
              <th scope="col">商品</th>
              <th scope="col" class="text-right">未結</th>
              <th v-for="f in QTY_FIELDS" :key="f.key" scope="col" class="w-num">{{ f.label }}</th>
              <th scope="col" class="w-unit">單位</th>
            </tr>
          </thead>
          <tbody v-for="row in rows" :key="row.line.purchaseOrderLineId">
            <tr :class="{ 'has-extra': hasException(row) || shownError(row) }">
              <th scope="row">
                <span class="mono">{{ row.line.itemCode }}</span>
                <span class="sub">{{ row.line.itemName }}</span>
              </th>
              <td class="num mono">{{ formatFactor(row.line.openQuantity) }}</td>
              <td v-for="f in QTY_FIELDS" :key="f.key">
                <el-input-number
                  v-model="row[f.key]"
                  :min="0"
                  :precision="decimalsOf(row)"
                  :controls="false"
                  :disabled="isSubmitting"
                  class="qty"
                  :class="{ invalid: shownError(row) }"
                  :aria-label="`${row.line.itemCode} ${f.label}`"
                  @blur="row.touched = true"
                />
              </td>
              <td class="unit">{{ unitName(row) }}</td>
            </tr>
            <tr v-if="hasException(row) || shownError(row)" class="extra">
              <td colspan="7">
                <el-input
                  v-if="hasException(row)"
                  v-model="row.exceptionReason"
                  maxlength="500"
                  :disabled="isSubmitting"
                  placeholder="異常原因，例如：外箱破損、規格不符"
                  :aria-label="`${row.line.itemCode} 異常原因`"
                  class="reason"
                  @blur="row.touched = true"
                />
                <p v-if="shownError(row)" class="row-error" role="alert">{{ shownError(row) }}</p>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 第二步：只列這次有收的明細，原樣確認 -->
      <div v-else class="table-wrap">
        <table class="table review">
          <caption class="sr-only">
            本次過帳的收貨數量
          </caption>
          <thead>
            <tr>
              <th scope="col">商品</th>
              <th scope="col" class="text-right">實收</th>
              <th scope="col" class="text-right">合格（入庫）</th>
              <th scope="col" class="text-right">損壞</th>
              <th scope="col" class="text-right">規格不符</th>
              <th scope="col">異常原因</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in picked" :key="row.line.purchaseOrderLineId">
              <td>
                <span class="mono">{{ row.line.itemCode }}</span>
                <span class="sub">{{ row.line.itemName }}</span>
              </td>
              <td class="num">
                <span class="mono">{{ formatFactor(row.receivedQuantity) }}</span>
                {{ unitName(row) }}
              </td>
              <td class="num accepted">
                <span class="mono">{{ formatFactor(row.acceptedQuantity) }}</span>
                {{ unitName(row) }}
              </td>
              <td class="num">
                <span class="mono">{{ formatFactor(row.damagedQuantity ?? 0) }}</span>
                {{ unitName(row) }}
              </td>
              <td class="num">
                <span class="mono">{{ formatFactor(row.nonconformingQuantity ?? 0) }}</span>
                {{ unitName(row) }}
              </td>
              <td>{{ row.exceptionReason.trim() || '—' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <p v-if="formError" class="error" role="alert">{{ formError }}</p>
    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <template v-if="step === 'edit'">
        <el-button text @click="open = false">取消</el-button>
        <el-button type="primary" @click="goReview">下一步</el-button>
      </template>
      <template v-else>
        <p class="notice danger" role="note">
          <AppIcon
            name="alert"
            :size="15"
          />過帳後收貨紀錄無法修改或刪除，僅合格數量會入庫。數量有誤請回上一步修改。
        </p>
        <el-button text :disabled="isSubmitting" @click="step = 'edit'">上一步</el-button>
        <el-button type="primary" :loading="isSubmitting" @click="submit">確認過帳</el-button>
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

.lead {
  margin-top: 6px;
  font-size: 13px;
  color: var(--ink-3);
}

.facts {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 32px;
  margin: 0 0 16px;
}

.facts > div {
  display: flex;
  align-items: center;
  gap: 10px;
}

.facts dt {
  font-size: 13px;
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}

.date {
  width: 160px;
}

.table-wrap {
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

/* 欄位標題（實收、合格、損壞…）：字級與粗細同清單頁的標題列，預設的 10.5px 太小 */
.entry thead th,
.review thead th {
  padding-block: 10px;
  font-family: var(--font-sans);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: var(--ink-2);
}

/* 欄與欄之間用灰線分開，同庫存調整的確認頁 */
.review th + th,
.review td + td {
  border-left: 1px solid var(--line-soft);
}

.entry th[scope='row'] {
  font-weight: 500;
  text-align: left;
}

.entry .w-num {
  width: 104px;
}

.entry .w-unit {
  width: 56px;
}

.entry .has-extra td,
.entry .has-extra th {
  border-bottom: 0;
}

.extra td {
  padding-top: 0;
}

.qty {
  width: 100%;
}

.unit {
  font-size: 13px;
  color: var(--ink-2);
}

.reason {
  width: 100%;
}

.sub {
  margin-left: 8px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.num {
  text-align: right;
  white-space: nowrap;
}

.accepted {
  font-weight: 700;
  color: var(--success);
}

.invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.row-error {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.4;
  color: var(--danger);
}

.notice {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 13.5px;
  line-height: 1.5;
  text-align: left;
}

.notice.danger {
  color: var(--danger);
}

.notice .icon {
  flex: none;
  margin-top: 2px;
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 13px;
  font-weight: 600;
}
</style>
