<script setup>
import { computed } from 'vue'

import { fetchCompanyItem } from '@/api/companyItems'
import { fetchUnits } from '@/api/units'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'

// 核准詳情 → 送審的商品資料。待核准期間商品不能修改，所以看到的就是送審內容。
const props = defineProps({
  itemId: { type: Number, required: true },
})

const { data: item, isLoading, error } = useAsync(() => fetchCompanyItem(props.itemId))
const { data: units } = useAsync(fetchUnits)

const conversionsText = computed(() => {
  const list = (item.value?.unitConversions ?? []).filter((c) => !c.baseUnit)
  if (!list.length) return '未設定'
  const base = unitLabel(units.value, item.value.baseUnit)
  return list
    .map((c) => `1 ${unitLabel(units.value, c.unit)}＝${formatFactor(c.factor)} ${base}`)
    .join('、')
})
</script>

<template>
  <p v-if="error" class="state error" role="alert">{{ error.message }}</p>
  <p v-else-if="isLoading && !item" class="state">載入中…</p>
  <dl v-else-if="item" class="facts">
    <div>
      <dt>公司料號</dt>
      <dd class="mono">{{ item.itemCode }}</dd>
    </div>
    <div>
      <dt>品名</dt>
      <dd>{{ item.name }}</dd>
    </div>
    <div>
      <dt>庫存基準單位</dt>
      <dd>{{ unitLabel(units, item.baseUnit) }}</dd>
    </div>
    <div class="wide">
      <dt>單位換算</dt>
      <dd>{{ conversionsText }}</dd>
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
