<script setup>
import { RouterLink } from 'vue-router'

import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useAsync } from '@/composables/useAsync'
import { loadCompanyItemMappings } from '@/utils/companyItemMappings'

// 商品詳情 →「客戶料號對應」：哪些客戶用自己的料號對應到這項商品；點客戶料號進入它的詳情。
// 後端沒有依公司料號篩選的參數，先用關鍵字（料號）查、把分頁讀完，再依商品 id 過濾（loadCompanyItemMappings）。
const props = defineProps({
  itemId: { type: Number, required: true },
  itemCode: { type: String, required: true },
})

const {
  data: mappings,
  isLoading,
  error,
  reload,
} = useAsync(() => loadCompanyItemMappings(fetchCustomerItemMappings, props.itemId, props.itemCode))
</script>

<template>
  <section class="card" aria-labelledby="item-mappings-title">
    <div class="card-head">
      <h3 id="item-mappings-title">
        <AppIcon name="tag" />客戶料號對應
        <span v-if="mappings" class="count mono">{{
          String(mappings.length).padStart(2, '0')
        }}</span>
      </h3>
    </div>

    <p v-if="error" class="state error" role="alert">
      {{ error.message }} <button type="button" class="btn" @click="reload">重新載入</button>
    </p>
    <div v-else class="table-wrap" :aria-busy="isLoading">
      <table class="table">
        <caption class="sr-only">
          對應到此商品的客戶料號
        </caption>
        <thead>
          <tr>
            <th scope="col">客戶</th>
            <th scope="col">客戶料號</th>
            <th scope="col">狀態</th>
          </tr>
        </thead>
        <tbody>
          <tr v-if="isLoading && !mappings">
            <td colspan="3" class="state loading-hint">載入中…</td>
          </tr>
          <tr v-for="m in mappings ?? []" :key="m.id">
            <td>
              {{ m.customer.name }}
              <span class="mono sub">{{ m.customer.customerCode }}</span>
            </td>
            <td class="mono">
              <RouterLink
                :to="{ name: 'customerItemMappingDetail', params: { id: m.id } }"
                class="doc-link"
              >
                {{ m.customerItemCode }}
              </RouterLink>
            </td>
            <td><StatusTag map="master" :code="m.status" /></td>
          </tr>
          <tr v-if="!isLoading && mappings && !mappings.length">
            <td colspan="3" class="state">尚無客戶對應到此商品</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<style scoped>
.count {
  margin-left: 4px;
  font-size: 14px;
  font-weight: 700;
  color: var(--ink-3);
}

.sub {
  margin-left: 8px;
  font-size: 13px;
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
