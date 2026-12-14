<script setup>
import { watch } from 'vue'
import { RouterLink } from 'vue-router'

import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import StatusTag from '@/components/StatusTag.vue'
import { useAsync } from '@/composables/useAsync'

// 客戶詳情 →「客戶料號」分頁籤：只列此客戶的客戶料號對應（GET /customer-item-mappings?customerId=）。
// 這裡只看不新增；點客戶料號進入詳情，價格在那裡看與新增。
// 標題和筆數顯示在分頁籤上，所以這裡不畫卡片與標題；查到的總筆數用 total-change 回報給父元件。
const props = defineProps({
  customerId: { type: Number, required: true },
})
const emit = defineEmits(['total-change'])

const { data, isLoading, error, reload } = useAsync(() =>
  fetchCustomerItemMappings({ customerId: props.customerId, page: 0, size: 100 }),
)

watch(
  () => data.value?.totalElements,
  (total) => emit('total-change', total ?? null),
)
</script>

<template>
  <div>
    <p v-if="error" class="state error" role="alert">
      {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
    </p>
    <div v-else class="table-wrap" :aria-busy="isLoading">
      <table class="table">
        <caption class="sr-only">
          此客戶的客戶料號
        </caption>
        <thead>
          <tr>
            <th scope="col">客戶料號</th>
            <th scope="col">公司料號</th>
            <th scope="col">品名</th>
            <th scope="col">狀態</th>
          </tr>
        </thead>
        <tbody>
          <tr v-if="isLoading && !data">
            <td colspan="4" class="state loading-hint">載入中…</td>
          </tr>
          <tr v-for="m in data?.content ?? []" :key="m.id">
            <td class="mono">
              <RouterLink
                :to="{ name: 'customerItemMappingDetail', params: { id: m.id } }"
                class="doc-link"
              >
                {{ m.customerItemCode }}
              </RouterLink>
            </td>
            <td class="mono">{{ m.companyItem.itemCode }}</td>
            <td>{{ m.companyItem.name }}</td>
            <td><StatusTag map="master" :code="m.status" /></td>
          </tr>
          <tr v-if="!isLoading && data && !data.content.length">
            <td colspan="4" class="state">此客戶尚未建立客戶料號</td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style scoped>
.state {
  padding: 32px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

.doc-link {
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.doc-link:hover {
  text-decoration: underline;
}

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}
</style>
