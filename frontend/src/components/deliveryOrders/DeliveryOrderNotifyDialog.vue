<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { createDeliveryOrder } from '@/api/deliveryOrders'
import AppIcon from '@/components/AppIcon.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { DELIVERY_METHOD_LABELS, decimalsOf } from '@/config/salesOrders'

// 通知出貨對話框（SAL-02，業務）。父元件用 ref 呼叫 open()，成功後收到 saved 事件。
// 只填這次要出的明細與數量（訂購單位），不出的留空；分批出貨就是分次通知（D-070）。
// 後端沒有提供「可通知量」，前端不自己算、不預填：只列出後端給的庫存預留、排定出貨、已出貨、已取消給業務參考，
// 填太多由後端擋下並回覆上限（後端訊息的上限是庫存基準單位）。交貨資料直接用銷售單的，不另外填。
const props = defineProps({
  order: { type: Object, default: null },
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['saved'])

const isOpen = ref(false)
const plannedShipmentDate = ref('')
const remark = ref('')
const quantities = reactive({}) // 銷售單明細 id → 本次出貨數量（訂購單位）
const tried = ref(false) // 按過送出才檢查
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

const lines = computed(() => props.order?.lines ?? [])
const isFilled = (line) => Number(quantities[line.id]) > 0
const filledLines = computed(() => lines.value.filter(isFilled))
const dateMissing = computed(() => tried.value && !plannedShipmentDate.value)
const linesMissing = computed(() => tried.value && !filledLines.value.length)
const isPickup = computed(() => props.order?.deliveryMethod === 'CUSTOMER_PICKUP')

function openDialog() {
  plannedShipmentDate.value = ''
  remark.value = ''
  for (const key of Object.keys(quantities)) delete quantities[key]
  tried.value = false
  error.value = null
  isOpen.value = true
}

async function submit() {
  tried.value = true
  if (!plannedShipmentDate.value || !filledLines.value.length) return

  isSubmitting.value = true
  error.value = null
  try {
    const saved = await createDeliveryOrder(props.order.id, {
      plannedShipmentDate: plannedShipmentDate.value,
      remark: remark.value.trim() || null,
      lines: filledLines.value.map((l) => ({
        salesOrderLineId: l.id,
        plannedQuantity: quantities[l.id],
      })),
    })
    isOpen.value = false
    emit('saved', saved)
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
    width="860px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        通知出貨
        <span class="mono code">{{ order?.soNumber }}</span>
      </h2>
    </template>

    <p class="note" role="note">
      <AppIcon name="info" :size="15" />
      請僅填寫本次出貨明細的數量；出貨數量以已預留且尚未排入其他出貨單者為限。
    </p>

    <div class="fields">
      <label class="field">
        <span class="label">預計出貨日<span class="required" aria-hidden="true">*</span></span>
        <el-date-picker
          v-model="plannedShipmentDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="選擇日期"
          :disabled="isSubmitting"
          :class="{ invalid: dateMissing }"
          aria-label="預計出貨日"
          class="date"
        />
        <span v-if="dateMissing" class="field-error" role="alert">請選擇預計出貨日</span>
      </label>
      <dl v-if="order" class="delivery">
        <div>
          <dt>交貨方式</dt>
          <dd>{{ DELIVERY_METHOD_LABELS[order.deliveryMethod] ?? '—' }}</dd>
        </div>
        <div v-if="!isPickup">
          <dt>交貨地址</dt>
          <dd>{{ order.deliveryAddress || '—' }}</dd>
        </div>
        <div>
          <dt>聯絡人</dt>
          <dd>{{ order.contactName || '—' }} {{ order.contactPhone }}</dd>
        </div>
      </dl>
    </div>

    <div class="table-wrap">
      <table class="table lines">
        <caption class="sr-only">
          本次出貨的數量
        </caption>
        <thead>
          <tr>
            <th scope="col">#</th>
            <th scope="col">客戶料號</th>
            <th scope="col" class="num">訂購</th>
            <th scope="col" class="num">庫存預留</th>
            <th scope="col" class="num">排定出貨</th>
            <th scope="col" class="num">已出貨</th>
            <th scope="col" class="num">已取消</th>
            <th scope="col" class="num input-col">本次出貨</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="l in lines" :key="l.id" :class="{ filled: isFilled(l) }">
            <td class="mono">{{ l.lineNo }}</td>
            <td class="mono">{{ l.customerItemCode }}</td>
            <td class="num mono">{{ formatFactor(l.quantity) }} {{ unitLabel(units, l.unit) }}</td>
            <td class="num mono">
              {{ formatFactor(l.supply?.reservedQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <td class="num mono">
              {{ formatFactor(l.supply?.deliveringQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <td class="num mono">
              {{ formatFactor(l.supply?.shippedQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <!-- 已核准的餘量取消（後端 cancelledQty），這部分不能再出貨 -->
            <td class="num mono" :class="{ cancelled: Number(l.supply?.cancelledQty) > 0 }">
              {{ formatFactor(l.supply?.cancelledQty ?? 0) }} {{ unitLabel(units, l.baseUnit) }}
            </td>
            <td class="num">
              <span class="qty">
                <el-input-number
                  v-model="quantities[l.id]"
                  :min="0"
                  :precision="decimalsOf(units, l.unit)"
                  :controls="false"
                  :disabled="isSubmitting"
                  :class="{ invalid: linesMissing }"
                  :aria-label="`第 ${l.lineNo} 行本次出貨數量`"
                />
                <span class="unit">{{ unitLabel(units, l.unit) }}</span>
              </span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div class="table-foot">
      <p class="hint">庫存預留、排定出貨、已出貨為庫存基準單位；本次出貨以訂購單位填寫。</p>
      <p class="count">本次出貨 {{ filledLines.length }} 項</p>
    </div>
    <p v-if="linesMissing" class="field-error" role="alert">請至少填寫一行出貨數量</p>

    <label class="field remark">
      <span class="label">備註<span class="opt">選填</span></span>
      <el-input
        v-model="remark"
        type="textarea"
        :rows="2"
        maxlength="500"
        show-word-limit
        :disabled="isSubmitting"
        placeholder="例如：客戶要求上午送達"
      />
    </label>

    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="submit">通知出貨</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
/* 有取消時標紅，提醒這一行不能再出那麼多 */
.cancelled {
  color: var(--danger);
}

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

.note {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 14px;
  padding: 10px 14px;
  border-radius: var(--r-lg);
  background: rgba(105, 176, 172, 0.14);
  font-size: 14px;
  color: var(--ink-2);
}

.note .icon {
  flex: none;
}

.fields {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 12px 32px;
  margin-bottom: 14px;
}

.field {
  display: grid;
  gap: 6px;
}

.label {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}

.required {
  margin-left: 2px;
  color: var(--danger);
}

.opt {
  margin-left: 6px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.date {
  width: 180px;
}

.delivery {
  display: grid;
  gap: 4px;
  margin: 0;
  font-size: 14px;
}

.delivery > div {
  display: flex;
  gap: 10px;
}

.delivery dt {
  min-width: 56px;
  color: var(--ink-3);
}

.delivery dd {
  margin: 0;
  color: var(--ink);
}

.table-wrap {
  overflow-x: auto;
}

.lines .num {
  text-align: right;
  white-space: nowrap;
}

.lines .input-col {
  width: 170px;
}

/* 有填數量的行加淡藍底色，一眼看出這次出哪幾行 */
.lines .filled td {
  background: var(--accent-soft);
}

.qty {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.qty .el-input-number {
  width: 110px;
}

.unit {
  min-width: 24px;
  font-size: 14px;
  text-align: left;
  color: var(--ink-2);
}

.invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
}

.table-foot {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
}

.hint {
  font-size: 14px;
  color: var(--ink-3);
}

.count {
  font-size: 14px;
  font-weight: 700;
  color: var(--accent-strong);
  white-space: nowrap;
}

.field-error {
  margin-top: 4px;
  font-size: 14px;
  color: var(--danger);
}

.remark {
  margin-top: 16px;
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 14px;
}
</style>
