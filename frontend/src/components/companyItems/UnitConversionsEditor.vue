<script setup>
import { computed } from 'vue'

import AppIcon from '@/components/AppIcon.vue'
import { emptyConversion, unitLabel } from '@/config/companyItems'

// 單位換算的編輯列：「1 [單位] ＝ [數量] [庫存基準單位]」。新增商品對話框和詳情頁的換算對話框共用。
// 下拉選單排除庫存基準單位與其他列已選的單位。
const rows = defineModel({ type: Array, required: true })

const props = defineProps({
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name }]
  baseUnit: { type: String, default: '' },
  disabled: { type: Boolean, default: false },
})

const optionsFor = (index) =>
  props.units.filter(
    (u) =>
      u.code === rows.value[index].unit ||
      (u.code !== props.baseUnit && !rows.value.some((row) => row.unit === u.code)),
  )

const baseText = computed(() =>
  props.baseUnit ? unitLabel(props.units, props.baseUnit) : '基準單位',
)

const add = () => rows.value.push(emptyConversion())
const remove = (index) => rows.value.splice(index, 1)
</script>

<template>
  <div class="editor">
    <ul v-if="rows.length" class="rows">
      <li v-for="(row, index) in rows" :key="index" class="row">
        <span class="fixed">1</span>
        <el-select
          v-model="row.unit"
          class="unit"
          placeholder="單位"
          :disabled="disabled"
          :aria-label="`第 ${index + 1} 列的換算單位`"
        >
          <el-option v-for="u in optionsFor(index)" :key="u.code" :label="u.name" :value="u.code" />
        </el-select>
        <span class="fixed">＝</span>
        <el-input-number
          v-model="row.factor"
          class="factor"
          :min="0"
          :controls="false"
          placeholder="數量"
          :disabled="disabled"
          :aria-label="`第 ${index + 1} 列換算為${baseText}的數量`"
        />
        <span class="base">{{ baseText }}</span>
        <button
          type="button"
          class="icon-btn"
          :disabled="disabled"
          :aria-label="`移除第 ${index + 1} 列換算`"
          @click="remove(index)"
        >
          <AppIcon name="trash" :size="16" />
        </button>
      </li>
    </ul>

    <!-- 按鈕和提示放同一列，垂直置中對齊 -->
    <div class="add-row">
      <button type="button" class="add" :disabled="disabled || !baseUnit" @click="add">
        <AppIcon name="plus" :size="15" />新增換算
      </button>
      <span v-if="!baseUnit" class="hint">請先選擇庫存基準單位</span>
    </div>
  </div>
</template>

<style scoped>
.editor {
  width: 100%;
}

.rows {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0 0 10px;
  padding: 0;
  list-style: none;
}

.row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.fixed,
.base {
  font-size: 14px;
  color: var(--ink-2);
}

.base {
  min-width: 36px;
}

.unit {
  width: 120px;
}

.factor {
  width: 140px;
}

.icon-btn {
  display: inline-flex;
  margin-left: auto;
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

.add-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 10px;
  line-height: 1.5;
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

.hint {
  font-size: 13px;
  color: var(--ink-3);
}
</style>
