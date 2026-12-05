<script setup>
import AppIcon from './AppIcon.vue'
defineProps({
  config: { type: Object, required: true },
  sortKey: { type: String, default: '' },
  sortDirection: { type: String, default: '' },
  sortField: { type: Object, default: null },
})
const searchKeyword = defineModel('searchKeyword', { type: String, default: '' })
const emit = defineEmits(['primary', 'sort-key-change', 'sort-direction-change'])
</script>
<template>
  <div class="head-tools">
    <div v-if="config.sortFields && config.paged && config.sortPlacement !== 'header'" class="sort">
      <span>排序</span>
      <el-select
        :model-value="sortKey"
        class="sort-field"
        aria-label="排序依據"
        @update:model-value="(value) => emit('sort-key-change', value)"
      >
        <el-option v-for="f in config.sortFields" :key="f.key" :label="f.label" :value="f.key" />
      </el-select>
      <el-select
        :model-value="sortDirection"
        class="sort-direction"
        aria-label="排序順序"
        @update:model-value="(value) => emit('sort-direction-change', value)"
      >
        <el-option :label="sortField?.asc" value="asc" />
        <el-option :label="sortField?.desc" value="desc" />
      </el-select>
    </div>
    <label v-if="!config.noSearch" class="filter">
      <AppIcon name="search" :size="15" />
      <span class="sr-only">在{{ config.title }}中搜尋</span>
      <input
        v-model="searchKeyword"
        type="search"
        :placeholder="config.searchPlaceholder || `搜尋${config.title}`"
      />
    </label>
    <button
      v-if="config.primaryAction"
      type="button"
      class="btn btn-primary add"
      @click="emit('primary')"
    >
      <span class="lead"><AppIcon name="plus" :size="16" />{{ config.primaryAction }}</span>
    </button>
  </div>
</template>
<style scoped>
.head-tools {
  display: flex;
  align-items: center;
  gap: 10px;
}

.btn.add {
  min-width: 0;
  justify-content: center;
}

.filter {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 220px;
  padding: 6px 12px;
  border: 1px solid rgba(43, 95, 117, 0.18);
  border-radius: var(--r-md);
  background: var(--subtle);
  color: var(--ink-3);
}

.filter:focus-within {
  border-color: var(--accent);
}

.filter input {
  flex: 1;
  min-width: 0;
  border: 0;
  background: transparent;
  font-size: 13px;
}

.filter input:focus {
  outline: none;
}

.sort {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--ink-3);
}

.sort-field {
  width: 140px;
}

.sort-direction {
  width: 110px;
}

.btn .lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
</style>
