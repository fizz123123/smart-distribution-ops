<script setup>
import { computed } from 'vue'

import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useAsync } from '@/composables/useAsync'

// 商品詳情 →「客戶料號對應」：哪些客戶用自己的料號對應到這項商品。
// 後端沒有依公司料號篩選的參數，先用關鍵字（料號）查，再依商品 id 過濾。
const props = defineProps({
  itemId: { type: Number, required: true },
  itemCode: { type: String, required: true },
})

const { data, isLoading, error, reload } = useAsync(() =>
  fetchCustomerItemMappings({ keyword: props.itemCode, page: 0, size: 100 }),
)

const mappings = computed(() =>
  (data.value?.content ?? []).filter((m) => m.companyItem.id === props.itemId),
)
</script>

<template>
  <section class="card" aria-labelledby="item-mappings-title">
    <div class="card-head">
      <h3 id="item-mappings-title">
        <AppIcon name="tag" />客戶料號對應
        <span v-if="data" class="count mono">{{ String(mappings.length).padStart(2, '0') }}</span>
      </h3>
    </div>

    <p v-if="error" class="state error" role="alert">
      {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
    </p>
    <div v-else class="table-wrap" :aria-busy="isLoading">
      <table class="table">
        <caption class="sr-only">
          對應到這項商品的客戶料號
        </caption>
        <thead>
          <tr>
            <th scope="col">客戶</th>
            <th scope="col">客戶料號</th>
            <th scope="col">狀態</th>
          </tr>
        </thead>
        <tbody>
          <tr v-if="isLoading && !data">
            <td colspan="3" class="state">載入中…</td>
          </tr>
          <tr v-for="m in mappings" :key="m.id">
            <td>
              {{ m.customer.name }}
              <span class="mono sub">{{ m.customer.customerCode }}</span>
            </td>
            <td class="mono">{{ m.customerItemCode }}</td>
            <td><StatusTag map="master" :code="m.status" /></td>
          </tr>
          <tr v-if="!isLoading && data && !mappings.length">
            <td colspan="3" class="state">還沒有客戶對應到這項商品</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<style scoped>
.count {
  margin-left: 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-3);
}

.sub {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ink-3);
}

.state {
  padding: 32px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}
</style>
