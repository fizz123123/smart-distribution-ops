<script setup>
import { fetchCustomer } from '@/api/customers'
import { useAsync } from '@/composables/useAsync'
import { paymentTermLabel } from '@/config/customers'

// 核准詳情 → 送審的客戶資料。待核准期間客戶不能修改，所以看到的就是送審內容。
const props = defineProps({
  customerId: { type: Number, required: true },
})

const { data: customer, isLoading, error } = useAsync(() => fetchCustomer(props.customerId))
</script>

<template>
  <p v-if="error" class="state error" role="alert">{{ error.message }}</p>
  <p v-else-if="isLoading && !customer" class="state">載入中…</p>
  <dl v-else-if="customer" class="facts">
    <div>
      <dt>客戶編號</dt>
      <dd class="mono">{{ customer.customerCode }}</dd>
    </div>
    <div>
      <dt>統一編號</dt>
      <dd class="mono">{{ customer.taxId || '—' }}</dd>
    </div>
    <div>
      <dt>付款條件</dt>
      <dd>{{ paymentTermLabel(customer.paymentTerm) }}</dd>
    </div>
    <div>
      <dt>聯絡人</dt>
      <dd>{{ customer.contactName || '—' }}</dd>
    </div>
    <div>
      <dt>電話</dt>
      <dd class="mono">{{ customer.phone || '—' }}</dd>
    </div>
    <div>
      <dt>Email</dt>
      <dd class="mono">{{ customer.email || '—' }}</dd>
    </div>
    <div class="wide">
      <dt>地址</dt>
      <dd>{{ customer.address || '—' }}</dd>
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
