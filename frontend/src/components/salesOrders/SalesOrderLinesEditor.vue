<script setup>
import AppIcon from '@/components/AppIcon.vue'
import { emptyLine } from '@/config/salesOrders'
import { formatMoney } from '@/utils/format'

// 訂單明細的編輯列：客戶料號、數量、單位、未稅單價與小計（只負責畫面）。
// 選項由訂單對話框準備：itemOptions＝這位客戶啟用中的客戶料號，每筆附可用單位與換算。
// 單位旁的小標籤是商品主檔的換算，例如箱旁邊的「50 支」；基準單位沒有標籤。
//
// 未稅單價一律是輸入框，價格由訂單對話框依訂單日期向後端查好，用 priceOf(row) 取得：
// - 客戶價格：帶入後鎖住，不能改。
// - 標準售價（沒有客戶價格時）：帶入後可以往上調，不能低於帶入的價格（底價）。
// - 沒有價格：鎖住並提醒，可以存草稿但不能送審。
// 能不能改看後端回傳的 unitPriceEditable，這裡不自己判斷。有調整時存在 row.requestedUnitPrice，沒調整就是 undefined。
//
// 交期：每一行可以填自己的交期（row.requestedDeliveryDate）；不填就沿用表頭的要求交期，後端也是這樣處理。
// 同一個客戶料號、單位可以分不同交期各開一行。
const rows = defineModel({ type: Array, required: true })

const props = defineProps({
  itemOptions: { type: Array, default: () => [] }, // [{ id, label, units: [{ value, label, factorText }] }]
  // (row) => { status: 'loading' | 'ready' | 'error', current, error } 或 null（還沒選料號與單位）
  priceOf: { type: Function, required: true },
  headerDeliveryDate: { type: String, default: '' }, // 表頭的要求交期，沒填交期的行沿用它
  disabled: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
})

const PRICE_SOURCE_LABELS = { CUSTOMER_PRICE: '客戶價格', STANDARD_PRICE: '標準售價' }

const optionOf = (row) => props.itemOptions.find((o) => o.id === row.customerItemMappingId)
const unitOf = (row) => optionOf(row)?.units.find((u) => u.value === row.unit)

// 後端帶入的價格（底價）；還沒查到或沒有價格時是 null
const currentOf = (row) => props.priceOf(row)?.current ?? null
const listPriceOf = (row) => (currentOf(row) ? Number(currentOf(row).unitPriceExcludingTax) : null)
// 輸入框顯示的單價：業務調過就顯示調過的，否則顯示底價
const shownPriceOf = (row) => row.requestedUnitPrice ?? listPriceOf(row) ?? undefined
const canEditPrice = (row) => currentOf(row)?.unitPriceEditable === true
const pricePlaceholder = (row) => {
  const result = props.priceOf(row)
  if (!result) return '—'
  if (result.status === 'loading') return '查詢中…'
  return result.status === 'error' ? '查詢失敗' : '無價格'
}
// 小計只是填單時的參考，實際金額以後端存檔後回傳的為準
const lineAmount = (row) => {
  const price = shownPriceOf(row)
  return price == null || !(Number(row.quantity) > 0) ? null : Number(row.quantity) * price
}

// 改回底價或清空，就當作沒有調整
function changePrice(row, value) {
  row.requestedUnitPrice = value == null || value === listPriceOf(row) ? undefined : value
}

// 換了客戶料號，單位預設成庫存基準單位；價格會重新帶入，之前調過的單價不留
function changeItem(row, id) {
  row.customerItemMappingId = id
  row.unit = props.itemOptions.find((o) => o.id === id)?.units[0]?.value ?? ''
  row.requestedUnitPrice = undefined
}

function changeUnit(row, unit) {
  row.unit = unit
  row.requestedUnitPrice = undefined
}

const add = () => rows.value.push(emptyLine())
const remove = (index) => rows.value.splice(index, 1)
</script>

<template>
  <div class="lines">
    <div v-if="rows.length" class="row head" aria-hidden="true">
      <span>客戶料號</span>
      <span>數量</span>
      <span>單位</span>
      <span class="num">未稅單價</span>
      <span>交期</span>
      <span class="num">小計</span>
      <span></span>
    </div>
    <div v-for="(row, index) in rows" :key="index" class="line">
      <div class="row">
        <el-select
          :model-value="row.customerItemMappingId"
          filterable
          placeholder="選擇客戶料號"
          class="fill"
          :disabled="disabled"
          :loading="loading"
          :aria-label="`第 ${index + 1} 行客戶料號`"
          @update:model-value="changeItem(row, $event)"
        >
          <el-option v-for="o in itemOptions" :key="o.id" :label="o.label" :value="o.id" />
        </el-select>
        <el-input-number
          v-model="row.quantity"
          :min="0"
          :controls="false"
          placeholder="數量"
          class="fill"
          :disabled="disabled"
          :aria-label="`第 ${index + 1} 行數量`"
        />
        <el-select
          :model-value="row.unit"
          placeholder="單位"
          class="fill"
          :disabled="disabled || !row.customerItemMappingId"
          :aria-label="`第 ${index + 1} 行單位`"
          @update:model-value="changeUnit(row, $event)"
        >
          <template #label="{ label }">
            <span class="unit">
              {{ label }}
              <span v-if="unitOf(row)?.factorText" class="factor">{{
                unitOf(row).factorText
              }}</span>
            </span>
          </template>
          <el-option
            v-for="u in optionOf(row)?.units ?? []"
            :key="u.value"
            :label="u.label"
            :value="u.value"
          >
            <span class="unit in-option">
              {{ u.label }}
              <span v-if="u.factorText" class="factor">{{ u.factorText }}</span>
            </span>
          </el-option>
        </el-select>
        <el-input-number
          :model-value="shownPriceOf(row)"
          :min="listPriceOf(row) ?? 0"
          :precision="2"
          :controls="false"
          :placeholder="pricePlaceholder(row)"
          class="fill price-input"
          :disabled="disabled || !canEditPrice(row)"
          :aria-label="`第 ${index + 1} 行未稅單價`"
          @update:model-value="changePrice(row, $event)"
        />
        <el-date-picker
          v-model="row.requestedDeliveryDate"
          type="date"
          value-format="YYYY-MM-DD"
          :placeholder="headerDeliveryDate || '沿用訂單交期'"
          class="fill date-input"
          :disabled="disabled"
          :aria-label="`第 ${index + 1} 行交期，未填寫時沿用訂單的要求交期`"
        />
        <span class="num mono">{{
          lineAmount(row) == null ? '—' : formatMoney(lineAmount(row))
        }}</span>
        <button
          type="button"
          class="icon-btn"
          :disabled="disabled"
          :aria-label="`移除第 ${index + 1} 行`"
          @click="remove(index)"
        >
          <AppIcon name="trash" :size="16" />
        </button>
      </div>
      <!-- 每一行下面說明這個單價是哪一種價格、能不能改 -->
      <template v-if="priceOf(row)">
        <p v-if="priceOf(row).status === 'error'" class="row-hint" role="alert">
          查無價格：{{ priceOf(row).error.message }}
        </p>
        <p
          v-else-if="priceOf(row).status === 'ready' && !currentOf(row)"
          class="row-hint"
          role="alert"
        >
          訂單日期當天沒有有效價格，可先儲存為草稿；送審前請至「客戶料號與價格」新增價格並經主管覆核。
        </p>
        <p v-else-if="currentOf(row)" class="row-note">
          {{ PRICE_SOURCE_LABELS[currentOf(row).source] ?? currentOf(row).source }}
          <span class="mono">{{ formatMoney(listPriceOf(row)) }}</span
          >・{{ canEditPrice(row) ? '可向上調整，不得低於此價格' : '無法修改' }}
        </p>
      </template>
    </div>

    <button type="button" class="add" :disabled="disabled || !itemOptions.length" @click="add">
      <AppIcon name="plus" :size="15" />新增明細
    </button>
  </div>
</template>

<style scoped>
.lines {
  width: 100%;
}

.row {
  display: grid;
  /* 單位欄要放得下換算標籤，例如「箱 50 支」 */
  grid-template-columns: minmax(0, 2.4fr) 100px 140px 120px 148px 104px 32px;
  gap: 8px;
  align-items: center;
  margin-bottom: 8px;
}

.line {
  margin-bottom: 8px;
}

.line .row {
  margin-bottom: 0;
}

/* 輸入框跟著欄寬，不會互相重疊 */
.fill {
  width: 100%;
}

.row-hint {
  margin: 4px 0 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--danger);
}

.row-note {
  margin: 4px 0 0;
  font-size: 14px;
  color: var(--ink-3);
}

/* 日期選擇器預設固定 220px 寬，改成跟著欄寬（它的最外層不帶這個元件的 scope，所以用 :deep） */
.row :deep(.date-input.el-date-editor) {
  --el-date-editor-width: 100%;
  width: 100%;
}

/* 單價靠右對齊，和小計對齊 */
.price-input :deep(.el-input__inner) {
  text-align: right;
}

/* 明細欄位標題：字級與粗細同表格標題列 */
.row.head {
  margin-bottom: 4px;
  font-size: 14px;
  font-weight: 600;
  color: var(--ink-2);
}

.num {
  text-align: right;
  font-size: 14.5px;
}

/* 單位在左、換算標籤靠右，例如左邊「箱」、右邊「50 支」 */
.unit {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
}

/* 下拉選項右側預留了 32px，標籤往右多推一些，才會貼近邊緣 */
.unit.in-option {
  width: calc(100% + 20px);
  margin-right: -20px;
}

/* 單位換算的小標籤：微透明的綠底 */
.factor {
  flex: none;
  padding: 0 6px;
  border-radius: var(--r-sm);
  background: color-mix(in srgb, var(--success) 12%, transparent);
  font-size: 13.5px;
  font-weight: 600;
  line-height: 18px;
  color: var(--success);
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

.add:disabled {
  color: var(--ink-3);
  cursor: not-allowed;
}
</style>
