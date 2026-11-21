<script setup>
import AppIcon from '@/components/AppIcon.vue'
import { emptyLine } from '@/config/salesOrders'
import { formatMoney } from '@/utils/format'

// 訂單明細的編輯列：客戶料號、數量、單位，顯示目前生效的未稅單價與小計（只負責畫面）。
// 選項由訂單對話框準備：itemOptions＝這位客戶啟用中的客戶料號，每筆附可用單位、換算與生效價格。
// 單位旁的小標籤是商品主檔的換算，例如箱旁邊的「50 支」；基準單位沒有標籤。
const rows = defineModel({ type: Array, required: true })

const props = defineProps({
  itemOptions: { type: Array, default: () => [] }, // [{ id, label, units: [{ value, label, factorText, price }] }]
  disabled: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
})

const optionOf = (row) => props.itemOptions.find((o) => o.id === row.customerItemMappingId)
const unitOf = (row) => optionOf(row)?.units.find((u) => u.value === row.unit)
const lineAmount = (row) => {
  const price = unitOf(row)?.price
  return price == null || !(Number(row.quantity) > 0) ? null : Number(row.quantity) * price
}

// 換了客戶料號，單位預設成庫存基準單位
function changeItem(row, id) {
  row.customerItemMappingId = id
  row.unit = props.itemOptions.find((o) => o.id === id)?.units[0]?.value ?? ''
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
          v-model="row.unit"
          placeholder="單位"
          class="fill"
          :disabled="disabled || !row.customerItemMappingId"
          :aria-label="`第 ${index + 1} 行單位`"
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
        <span class="num mono" :class="{ missing: row.unit && unitOf(row)?.price == null }">
          {{
            !row.unit
              ? '—'
              : unitOf(row)?.price == null
                ? '無生效價格'
                : formatMoney(unitOf(row).price)
          }}
        </span>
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
      <p v-if="row.unit && unitOf(row) && unitOf(row).price == null" class="row-hint" role="alert">
        此計價單位尚無生效價格，請先至「客戶料號與價格」新增價格，並送交主管審核。
      </p>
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
  grid-template-columns: minmax(0, 2.4fr) 110px 150px 100px 110px 32px;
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
  font-size: 12px;
  font-weight: 600;
  color: var(--danger);
}

.row.head {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--ink-3);
}

.num {
  text-align: right;
  font-size: 13.5px;
}

.missing {
  font-size: 12px;
  font-weight: 600;
  color: var(--danger);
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
  font-size: 12px;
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
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
  cursor: pointer;
}

.add:disabled {
  color: var(--ink-3);
  cursor: not-allowed;
}
</style>
