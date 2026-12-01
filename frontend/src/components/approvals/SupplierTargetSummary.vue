<script setup>
import { fetchSupplier } from '@/api/suppliers'
import { useAsync } from '@/composables/useAsync'

// 核准詳情 → 送審的供應商資料。待核准期間供應商不能修改，所以看到的就是送審內容。
const props = defineProps({
  supplierId: { type: Number, required: true },
})

const { data: supplier, isLoading, error } = useAsync(() => fetchSupplier(props.supplierId))
</script>

<template>
  <p v-if="error" class="state error" role="alert">{{ error.message }}</p>
  <p v-else-if="isLoading && !supplier" class="state">載入中…</p>
  <dl v-else-if="supplier" class="facts">
    <div>
      <dt>供應商編號</dt>
      <dd class="mono">{{ supplier.supplierCode }}</dd>
    </div>
    <div>
      <dt>統一編號</dt>
      <dd class="mono">{{ supplier.taxId || '—' }}</dd>
    </div>
    <div>
      <dt>聯絡人</dt>
      <dd>{{ supplier.contactName || '—' }}</dd>
    </div>
    <div>
      <dt>電話</dt>
      <dd class="mono">{{ supplier.phone || '—' }}</dd>
    </div>
    <div>
      <dt>Email</dt>
      <dd class="mono">{{ supplier.email || '—' }}</dd>
    </div>
    <div class="wide">
      <dt>地址</dt>
      <dd>{{ supplier.address || '—' }}</dd>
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
