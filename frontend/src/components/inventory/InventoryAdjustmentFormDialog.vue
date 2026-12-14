<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { fetchInventoryBalances, postInventoryAdjustment } from '@/api/inventory'
import AppIcon from '@/components/AppIcon.vue'
import { formatFactor } from '@/config/companyItems'
import { ADJUSTMENT_REASON_LABELS, emptyAdjustmentLine } from '@/config/inventory'

// 新增庫存調整對話框（WH-02，倉管主管）。父元件用 ref 呼叫 open()，過帳成功後收到 saved 事件。
// open() 不帶參數是批次調整（可以多行）；open(companyItemId) 是單品調整（商品固定、只有一行）。
// 調整不走核准，送出就直接過帳；過帳後不能修改，登錄錯誤時另外「更正」。
// 所以分兩步：先填寫，再把填的內容列出來讓使用者確認一次才送出（只列填寫內容，不算調整後數量）。
// 商品選項用庫存清單的資料（倉管沒有查看公司料號的權限）；數量是庫存基準單位。
// 每次打開都重抓庫存，數字才是最新的；前端只比對數字擋明顯錯誤，後端仍會再驗證一次。
const props = defineProps({
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['saved'])

const REASON_OPTIONS = Object.entries(ADJUSTMENT_REASON_LABELS).map(([value, label]) => ({
  value,
  label,
}))

const emptyForm = () => ({ reasonType: 'COUNT_DIFFERENCE', description: '' })

const isOpen = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const lines = ref([])
const fixedItemId = ref(null)
const balances = shallowRef([])
const isLoadingBalances = ref(false)
const loadError = shallowRef(null)
const step = ref('edit')
const isSubmitting = ref(false)
const error = shallowRef(null)

const isSingle = computed(() => fixedItemId.value !== null)

// 期初庫存只能增加（後端 INVENTORY_OPENING_BALANCE_NOT_ALLOWED）
const isOpening = computed(() => form.reasonType === 'OPENING_BALANCE')
// 損壞只能減少：團隊設計的規則，後端沒有限制方向，由這裡固定
const isDamage = computed(() => form.reasonType === 'DAMAGE')
// 原因決定方向時（期初只能增加、損壞只能減少）的固定方向；其他原因可以自己選
const fixedDirection = computed(() => (isOpening.value ? 'IN' : isDamage.value ? 'OUT' : null))

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

const rules = {
  description: [
    { required: true, whitespace: true, message: '請說明調整原因', trigger: ['blur', 'change'] },
  ],
}

const balanceOf = (line) => balances.value.find((b) => b.companyItemId === line.companyItemId)
const unitOf = (line) => props.units.find((u) => u.code === balanceOf(line)?.baseUnit)
// 同一張調整的同一商品只能一行，已選過的商品不出現在其他行的選項
const optionsFor = (line) =>
  balances.value.filter(
    (b) => !lines.value.some((l) => l !== line && l.companyItemId === b.companyItemId),
  )

// 每行的錯誤：離開欄位後才檢查，按「下一步」時全部檢查（只比對後端給的數字，不做計算）
function itemError(line) {
  if (!line.companyItemId) return '請選擇商品'
  return ''
}

function quantityError(line) {
  const balance = balanceOf(line)
  if (!(Number(line.quantity) > 0)) return '數量必須大於 0'
  if (balance && line.direction === 'OUT' && Number(line.quantity) > Number(balance.availableQty)) {
    return `減少數量超過可用庫存（可用 ${formatFactor(balance.availableQty)} ${unitOf(line)?.name ?? ''}）`
  }
  return ''
}

const shownItemError = (line) => (line.itemTouched ? itemError(line) : '')
const shownQuantityError = (line) => (line.quantityTouched ? quantityError(line) : '')

async function loadBalances() {
  isLoadingBalances.value = true
  loadError.value = null
  try {
    const page = await fetchInventoryBalances({ page: 0, size: 100 })
    balances.value = page.content
  } catch (e) {
    loadError.value = e
  } finally {
    isLoadingBalances.value = false
  }
}

const newLine = (companyItemId = null) => ({
  ...emptyAdjustmentLine(),
  ...(fixedDirection.value ? { direction: fixedDirection.value } : {}),
  companyItemId,
  itemTouched: false,
  quantityTouched: false,
})

function openDialog(companyItemId = null) {
  Object.assign(form, emptyForm())
  fixedItemId.value = companyItemId
  lines.value = [newLine(companyItemId)]
  error.value = null
  step.value = 'edit'
  isOpen.value = true
  loadBalances()
}

function changeReason(value) {
  form.reasonType = value
  if (fixedDirection.value) lines.value.forEach((l) => (l.direction = fixedDirection.value))
}

const addLine = () => lines.value.push(newLine())
const removeLine = (index) => lines.value.splice(index, 1)

const payload = () => ({
  reasonType: form.reasonType,
  description: form.description.trim(),
  lines: lines.value.map((l) => ({
    companyItemId: l.companyItemId,
    quantityChangeBase: l.direction === 'OUT' ? -Number(l.quantity) : Number(l.quantity),
  })),
})

const reasonLabel = computed(() => ADJUSTMENT_REASON_LABELS[form.reasonType])

// 按「下一步」時把目前每一行都當成填過，還沒碰過的欄位也一起顯示錯誤；之後新增的行不受影響
async function goReview() {
  lines.value.forEach((l) => {
    l.itemTouched = true
    l.quantityTouched = true
  })
  const valid = await formRef.value?.validate().catch(() => false)
  const hasLineError = lines.value.some((l) => itemError(l) || quantityError(l))
  if (valid === false || hasLineError) return
  step.value = 'review'
}

async function submit() {
  isSubmitting.value = true
  error.value = null
  try {
    const saved = await postInventoryAdjustment(payload())
    isOpen.value = false
    emit('saved', saved)
  } catch (e) {
    error.value = e
    // 後端擋下時可能是庫存剛好被別人動過，重抓讓每一行顯示最新數字
    loadBalances()
  } finally {
    isSubmitting.value = false
  }
}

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
      <h2 class="title">{{ isSingle ? '庫存調整' : '批次調整' }}</h2>
      <p v-if="step === 'edit' && isSingle" class="lead">調整單項商品的庫存數量。</p>
      <p v-else-if="step === 'edit'" class="lead">
        可一次調整多項商品的庫存，所有商品將使用相同的調整類型與說明。如需使用不同類型，請分批調整。
      </p>
      <p v-else class="lead">請確認以下內容。</p>
    </template>

    <el-form
      v-show="step === 'edit'"
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      :disabled="isSubmitting"
      @submit.prevent="goReview"
    >
      <el-form-item label="類型" for="adjustment-reason" required>
        <el-select
          id="adjustment-reason"
          :model-value="form.reasonType"
          class="type-select"
          @update:model-value="changeReason"
        >
          <el-option v-for="o in REASON_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <p class="help">
          <AppIcon name="info" :size="14" />
          <span v-if="isOpening"
            >期初庫存僅能增加，且限尚無庫存異動或預留紀錄的商品，每項商品僅能設定一次。</span
          >
          <span v-else-if="isDamage"
            >損壞僅能減少庫存，調整數量不得超過可用庫存，已預留的數量不可扣減。</span
          >
          <span v-else>減少庫存時，調整數量不得超過可用庫存，已預留的數量不可扣減。</span>
        </p>
      </el-form-item>

      <el-form-item label="說明" prop="description" for="adjustment-description">
        <el-input
          id="adjustment-description"
          v-model="form.description"
          type="textarea"
          :rows="2"
          maxlength="500"
          show-word-limit
          placeholder="例如：11 月盤點，實際數量少 2 片"
        />
      </el-form-item>

      <el-form-item label="商品與數量" required>
        <p v-if="loadError" class="load-error" role="alert">
          {{ loadError.message }}
          <button type="button" class="btn" @click="loadBalances">重新載入</button>
        </p>
        <div class="lines" :class="{ single: isSingle }" :aria-busy="isLoadingBalances">
          <div class="row head" aria-hidden="true">
            <span>商品</span>
            <span>增減</span>
            <span>數量</span>
            <span>單位</span>
            <span v-if="!isSingle"></span>
          </div>
          <div v-for="(line, index) in lines" :key="index" class="line">
            <div class="row">
              <span v-if="isSingle" class="fixed-item">
                <template v-if="balanceOf(line)">
                  <span class="mono">{{ balanceOf(line).itemCode }}</span>
                  {{ balanceOf(line).name }}
                </template>
                <template v-else>載入中…</template>
              </span>
              <el-select
                v-else
                v-model="line.companyItemId"
                filterable
                placeholder="選擇商品"
                class="fill"
                :class="{ invalid: shownItemError(line) }"
                :loading="isLoadingBalances"
                :aria-label="`第 ${index + 1} 行商品`"
                :aria-invalid="!!shownItemError(line)"
                @visible-change="(visible) => !visible && (line.itemTouched = true)"
              >
                <el-option
                  v-for="b in optionsFor(line)"
                  :key="b.companyItemId"
                  :label="`${b.itemCode} ${b.name}`"
                  :value="b.companyItemId"
                />
              </el-select>
              <el-select
                v-model="line.direction"
                class="fill"
                :disabled="Boolean(fixedDirection)"
                :aria-label="`第 ${index + 1} 行增加或減少`"
              >
                <el-option label="增加" value="IN" />
                <el-option label="減少" value="OUT" />
              </el-select>
              <el-input-number
                v-model="line.quantity"
                :min="0"
                :precision="unitOf(line)?.decimalPlaces ?? 0"
                :controls="false"
                placeholder="數量"
                class="fill"
                :class="{ invalid: shownQuantityError(line) }"
                :aria-label="`第 ${index + 1} 行數量`"
                :aria-invalid="!!shownQuantityError(line)"
                @blur="line.quantityTouched = true"
              />
              <span class="unit">{{ unitOf(line)?.name ?? '—' }}</span>
              <button
                v-if="!isSingle"
                type="button"
                class="icon-btn"
                :disabled="lines.length === 1"
                :aria-label="`移除第 ${index + 1} 行`"
                @click="removeLine(index)"
              >
                <AppIcon name="trash" :size="16" />
              </button>
            </div>
            <p v-if="shownItemError(line)" class="row-error" role="alert">
              {{ shownItemError(line) }}
            </p>
            <p v-if="shownQuantityError(line)" class="row-error" role="alert">
              {{ shownQuantityError(line) }}
            </p>
            <p v-if="balanceOf(line)" class="row-hint">
              <span class="hint-label">庫存狀態</span>實體庫存：{{
                formatFactor(balanceOf(line).onHandQty)
              }}
              ｜ 已預留：{{ formatFactor(balanceOf(line).reservedQty) }} ｜ 可用庫存：{{
                formatFactor(balanceOf(line).availableQty)
              }}
            </p>
          </div>
          <button v-if="!isSingle" type="button" class="add" @click="addLine">
            <AppIcon name="plus" :size="15" />新增一行
          </button>
        </div>
      </el-form-item>
    </el-form>

    <!-- 第二步：把填寫的內容原樣列出來確認 -->
    <div v-if="step === 'review'" class="review">
      <div class="table-wrap">
        <table class="table">
          <caption class="sr-only">
            本次調整的商品與數量
          </caption>
          <thead>
            <tr>
              <th scope="col">商品</th>
              <th scope="col">增減</th>
              <th scope="col" class="text-right">數量</th>
              <th scope="col">單位</th>
              <th scope="col">類型</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(line, index) in lines" :key="index">
              <td>
                <span class="mono code">{{ balanceOf(line)?.itemCode }}</span>
                {{ balanceOf(line)?.name }}
              </td>
              <td :class="line.direction === 'OUT' ? 'minus' : 'plus'">
                {{ line.direction === 'OUT' ? '減少' : '增加' }}
              </td>
              <td class="num mono">{{ formatFactor(line.quantity) }}</td>
              <td>{{ unitOf(line)?.name ?? '—' }}</td>
              <td>{{ reasonLabel }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <dl class="facts">
        <dt>說明</dt>
        <dd class="pre">{{ form.description.trim() }}</dd>
      </dl>
    </div>

    <p v-if="error" class="error" role="alert">
      {{ error.message }}
    </p>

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
          />確認後將立即更新庫存，且無法直接修改。若整筆登錄有誤，請至異動歷程執行更正；若僅部分內容有誤，請另行建立庫存調整單補正差額。
        </p>
        <el-button text :disabled="isSubmitting" @click="step = 'edit'">上一步</el-button>
        <el-button type="primary" :loading="isSubmitting" @click="submit">確認調整</el-button>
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
  font-size: 14px;
  color: var(--ink-3);
}

.type-select {
  width: 220px;
}

.help {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  width: 100%;
  margin: 4px 0 0;
  font-size: 14px;
  line-height: 1.4;
  color: var(--accent-strong);
}

.help .icon {
  flex: none;
  margin-top: 1px;
}

.lines {
  width: 100%;
}

.row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 90px 110px 48px 32px;
  gap: 8px;
  align-items: center;
}

.lines.single .row {
  grid-template-columns: minmax(0, 1fr) 90px 110px 48px;
}

.row.head {
  margin-bottom: 4px;
  font-size: 13px;
  line-height: 1.4;
  color: var(--ink-3);
}

.line {
  margin-bottom: 8px;
}

.fill {
  width: 100%;
}

.unit {
  font-size: 14px;
  color: var(--ink-2);
}

.row-hint {
  margin: 4px 0 0;
  font-size: 14px;
  line-height: 1.4;
  color: var(--ink-3);
}

.row-error {
  margin: 4px 0 0;
  font-size: 14px;
  line-height: 1.4;
  color: var(--danger);
}

.hint-label {
  margin-right: 8px;
  color: var(--ink-2);
}

.fixed-item {
  min-width: 0;
  font-size: 14.5px;
  color: var(--ink);
}

.fixed-item .mono {
  margin-right: 6px;
  color: var(--ink-3);
}

.invalid :deep(.el-input__wrapper),
.invalid :deep(.el-select__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.load-error {
  width: 100%;
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--danger);
}

.icon-btn {
  display: inline-flex;
  padding: 6px;
  border: 0;
  border-radius: var(--r-md);
  background: none;
  color: var(--ink-3);
  cursor: pointer;
}

.icon-btn:hover:not(:disabled) {
  background: var(--danger-soft);
  color: var(--danger);
}

.icon-btn:disabled {
  cursor: not-allowed;
  opacity: 0.4;
}

.add {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 0;
  border: 0;
  background: none;
  font-size: 14px;
  font-weight: 600;
  color: var(--accent);
  cursor: pointer;
}

.review {
  display: grid;
  gap: 14px;
}

/* 確認頁的表格欄與欄之間用灰線分開 */
.review .table th + th,
.review .table td + td {
  border-left: 1px solid var(--line-soft);
}

.notice {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 14.5px;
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

.facts {
  margin: 0;
}

.facts dt {
  font-size: 13px;
  color: var(--ink-3);
}

.facts dd {
  margin: 2px 0 0;
  font-size: 15px;
  color: var(--ink);
}

.pre {
  white-space: pre-wrap;
}

.code {
  margin-right: 6px;
  color: var(--ink-3);
}

.plus {
  color: var(--success);
}

.minus {
  color: var(--danger);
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

@media (max-width: 640px) {
  .row,
  .lines.single .row {
    grid-template-columns: minmax(0, 1fr) 80px;
  }
}
</style>
