<script setup>
// 分析用的表格：columns 決定欄位，每一格可以用同名的 slot 自訂內容。
// columns：[{ key, label, numeric?, format? }]；numeric 靠右對齊；format(value) 轉成顯示文字。
defineProps({
  rows: { type: Array, default: () => [] },
  columns: { type: Array, required: true },
  label: { type: String, required: true }, // 表格名稱（給螢幕閱讀器）
  rowKey: { type: String, default: 'id' },
})
</script>

<template>
  <div class="table-wrap">
    <table class="table analysis-table">
      <caption class="sr-only">
        {{
          label
        }}
      </caption>
      <thead>
        <tr>
          <th v-for="col in columns" :key="col.key" scope="col" :class="{ num: col.numeric }">
            {{ col.label }}
          </th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="(row, i) in rows" :key="row[rowKey] ?? i">
          <td v-for="col in columns" :key="col.key" :class="{ num: col.numeric }">
            <slot :name="col.key" :row="row" :value="row[col.key]">{{
              col.format ? col.format(row[col.key]) : (row[col.key] ?? '—')
            }}</slot>
          </td>
        </tr>
        <tr v-if="!rows.length">
          <td :colspan="columns.length" class="empty">目前沒有符合條件的資料</td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.analysis-table th {
  font-family: var(--font-sans);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: var(--ink-2);
}

.analysis-table td {
  border-bottom: 1px solid var(--line);
  font-size: 14px;
}

.analysis-table tbody tr:last-child td {
  border-bottom: 1px solid var(--line);
}

.analysis-table td.num {
  font-size: 13.5px;
  font-weight: 500;
}

.empty {
  padding: 32px 14px !important;
  border-bottom: 0 !important;
  text-align: center;
  color: var(--ink-3);
}
</style>
