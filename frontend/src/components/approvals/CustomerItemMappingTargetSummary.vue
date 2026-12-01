<script setup>
import { fetchCustomerItemMapping } from '@/api/customerItemMappings'
import { fetchUnits } from '@/api/units'
import { useAsync } from '@/composables/useAsync'
import { unitLabel } from '@/config/companyItems'

// 核准詳情 → 送審的客戶料號：哪位客戶的哪個料號，對應到哪個公司料號。待核准期間不能修改，看到的就是送審內容。
const props = defineProps({
  mappingId: { type: Number, required: true },
})

const {
  data: mapping,
  isLoading,
  error,
} = useAsync(() => fetchCustomerItemMapping(props.mappingId))
const { data: units } = useAsync(fetchUnits)
</script>

<template>
  <p v-if="error" class="state error" role="alert">{{ error.message }}</p>
  <p v-else-if="isLoading && !mapping" class="state">載入中…</p>
  <dl v-else-if="mapping" class="facts">
    <div>
      <dt>客戶</dt>
      <dd>
        {{ mapping.customer.name }}
        <span class="mono sub">{{ mapping.customer.customerCode }}</span>
      </dd>
    </div>
    <div>
      <dt>客戶料號</dt>
      <dd class="mono">{{ mapping.customerItemCode }}</dd>
    </div>
    <div>
      <dt>庫存基準單位</dt>
      <dd>{{ unitLabel(units, mapping.companyItem.baseUnit) }}</dd>
    </div>
    <div>
      <dt>公司料號</dt>
      <dd class="mono">{{ mapping.companyItem.itemCode }}</dd>
    </div>
    <div class="wide">
      <dt>品名</dt>
      <dd>{{ mapping.companyItem.name }}</dd>
    </div>
  </dl>
</template>

<style scoped>
.facts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px 28px;
  margin: 0;
  padding: 18px 20px 20px;
}

.sub {
  margin-left: 6px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink-3);
}

.facts .wide {
  grid-column: 1 / -1;
}

.facts dt {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
  overflow-wrap: anywhere;
}

.state {
  padding: 24px 20px;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

@media (max-width: 640px) {
  .facts {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
