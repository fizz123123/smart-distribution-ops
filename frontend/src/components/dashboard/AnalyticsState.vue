<script setup>
// 一支分析資料的三種狀態：載入中、錯誤（可以重新載入）、有資料（顯示 slot）。
// state 是 useAnalytics 的 resources[名字]：{ data, loading, error }
defineProps({ state: { type: Object, required: true } })
defineEmits(['retry'])
</script>

<template>
  <div v-if="state.loading && !state.data" class="ana-state loading-hint" role="status">
    載入中…
  </div>
  <div v-else-if="state.error" class="ana-state ana-error" role="alert">
    <p>{{ state.error }}</p>
    <button type="button" class="btn" @click="$emit('retry')">重新載入</button>
  </div>
  <slot v-else-if="state.data" />
  <div v-else class="ana-state">尚無分析資料</div>
</template>
