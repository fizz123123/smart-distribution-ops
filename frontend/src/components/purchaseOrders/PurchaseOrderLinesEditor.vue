<script setup>
import AppIcon from '@/components/AppIcon.vue'

// 採購單明細的編輯列：商品、用途、數量、單位、未稅單價（只負責畫面）。
// 選項與查價由採購單對話框處理：選了商品或單位時發出 change-item、change-unit。
// 關聯訂單的明細（之後由「轉 PO」帶入）商品與單位固定，只能改數量與單價。
// 金額由後端計算，這裡不顯示小計。
const rows = defineModel({ type: Array, required: true })
const props = defineProps({
  itemOptions: { type: Array, default: () => [] }, // [{ id, label }]
  unitOptionsOf: { type: Function, required: true }, // companyItemId → [{ value, label }]
  decimalsOf: { type: Function, required: true }, // unit code → 小數位
  disabled: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
  showErrors: { type: Boolean, default: false }, // 按過「儲存並送審」：沒填單價改成紅字
})

const emit = defineEmits(['change-item', 'change-unit', 'add', 'remove'])

const itemLabel = (row) => props.itemOptions.find((o) => o.id === row.companyItemId)?.label ?? '—'
const priceMissing = (row) => props.showErrors && row.unitPriceExcludingTax == null
// 帶入的最近一次核准單價，使用者改了數字就不再顯示提示
const usesHistory = (row) =>
  row.historyPrice != null && Number(row.unitPriceExcludingTax) === Number(row.historyPrice)
</script>

<template>
  <div class="lines">
    <div v-if="rows.length" class="row head" aria-hidden="true">
      <span>商品</span>
      <span>用途</span>
      <span>數量</span>
      <span>單位</span>
      <span>未稅單價</span>
      <span></span>
    </div>

    <div v-for="(row, index) in rows" :key="index" class="line">
      <div class="row">
        <span v-if="row.source" class="fixed">{{ itemLabel(row) }}</span>
        <el-select
          v-else
          :model-value="row.companyItemId"
          filterable
          placeholder="選擇商品"
          class="fill"
          :disabled="disabled"
          :loading="loading"
          :aria-label="`第 ${index + 1} 行商品`"
          @update:model-value="emit('change-item', row, $event)"
        >
          <el-option v-for="o in itemOptions" :key="o.id" :label="o.label" :value="o.id" />
        </el-select>

        <span class="fixed">
          <template v-if="row.source">
            <span class="mono">{{ row.source.salesOrderNumber }}</span>
            <span class="sub mono">#{{ row.source.salesOrderLineNo }}</span>
          </template>
          <template v-else>一般補庫</template>
        </span>

        <el-input-number
          v-model="row.quantity"
          :min="0"
          :precision="decimalsOf(row.unit)"
          :controls="false"
          placeholder="數量"
          class="fill"
          :disabled="disabled"
          :aria-label="`第 ${index + 1} 行數量`"
        />

        <span v-if="row.source" class="fixed">
          {{ unitOptionsOf(row.companyItemId).find((u) => u.value === row.unit)?.label ?? '—' }}
        </span>
        <el-select
          v-else
          :model-value="row.unit"
          placeholder="單位"
          class="fill"
          :disabled="disabled || !row.companyItemId"
          :aria-label="`第 ${index + 1} 行單位`"
          @update:model-value="emit('change-unit', row, $event)"
        >
          <el-option
            v-for="u in unitOptionsOf(row.companyItemId)"
            :key="u.value"
            :label="u.label"
            :value="u.value"
          />
        </el-select>

        <el-input-number
          v-model="row.unitPriceExcludingTax"
          :min="0"
          :precision="2"
          :controls="false"
          placeholder="請輸入採購單價"
          class="fill"
          :class="{ invalid: priceMissing(row) }"
          :disabled="disabled"
          :aria-label="`第 ${index + 1} 行未稅單價`"
          :aria-invalid="priceMissing(row)"
        />

        <button
          type="button"
          class="icon-btn"
          :disabled="disabled"
          :aria-label="`移除第 ${index + 1} 行`"
          @click="emit('remove', index)"
        >
          <AppIcon name="trash" :size="16" />
        </button>
      </div>
      <p v-if="priceMissing(row)" class="row-error" role="alert">請輸入採購單價</p>
      <p v-else-if="usesHistory(row)" class="row-hint">採用最近一次核准單價</p>
    </div>

    <button type="button" class="add" :disabled="disabled" @click="emit('add')">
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
  grid-template-columns: minmax(0, 2fr) 110px 90px 90px 140px 32px;
  gap: 8px;
  align-items: center;
}

.line {
  margin-bottom: 8px;
}

/* 明細欄位標題：字級與粗細同表格標題列 */
.row.head {
  margin-bottom: 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
}

/* 輸入框跟著欄寬，不會互相重疊 */
.fill {
  width: 100%;
}

.fixed {
  min-width: 0;
  font-size: 13.5px;
  color: var(--ink);
}

.sub {
  margin-left: 6px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.row-hint {
  margin: 4px 0 0;
  font-size: 13px;
  text-align: right;
  color: var(--ink-3);
}

.row-error {
  margin: 4px 0 0;
  font-size: 13px;
  text-align: right;
  color: var(--danger);
}

.invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--danger) inset;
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
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
  cursor: pointer;
}

.add:disabled {
  color: var(--ink-3);
  cursor: not-allowed;
}

@media (max-width: 760px) {
  .row {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  }
}
</style>
