<script setup>
import { RouterLink } from 'vue-router'

import { fetchCustomerItemMapping } from '@/api/customerItemMappings'
import { fetchCustomerPrice, fetchCustomerPrices } from '@/api/customerPrices'
import { fetchUnits } from '@/api/units'
import { useAsync } from '@/composables/useAsync'
import { unitLabel } from '@/config/companyItems'
import { formatMoney } from '@/utils/format'

// 核准詳情 → 送覆核的價格，像視窗一樣由上往下排：客戶、客戶料號、商品，最後是價格變更。
// 價格資料只有代號，另外查客戶料號取得客戶與商品名稱；目前價格＝同一客戶料號、同一單位的生效價格。
const props = defineProps({
  priceId: { type: Number, required: true },
})

const { data, isLoading, error } = useAsync(async () => {
  const price = await fetchCustomerPrice(props.priceId)
  const [mapping, active] = await Promise.all([
    fetchCustomerItemMapping(price.customerItemMappingId),
    fetchCustomerPrices({
      customerItemMappingId: price.customerItemMappingId,
      status: 'ACTIVE',
      page: 0,
      size: 100,
    }),
  ])
  const current =
    active.content.find((p) => p.pricingUnit === price.pricingUnit && p.id !== price.id) ?? null
  return { price, mapping, current }
})
const { data: units } = useAsync(fetchUnits)
</script>

<template>
  <p v-if="error" class="state error" role="alert">{{ error.message }}</p>
  <p v-else-if="isLoading && !data" class="state">載入中…</p>
  <dl v-else-if="data" class="fields">
    <div>
      <dt>客戶</dt>
      <dd>
        {{ data.mapping.customer.name }}
        <span class="sub mono">{{ data.mapping.customer.customerCode }}</span>
      </dd>
    </div>
    <div>
      <dt>客戶料號</dt>
      <dd class="mono">
        <RouterLink
          :to="{
            name: 'customerItemMappingDetail',
            params: { id: data.price.customerItemMappingId },
          }"
          class="doc-link"
        >
          {{ data.price.customerItemCode }}
        </RouterLink>
      </dd>
    </div>
    <div>
      <dt>商品</dt>
      <dd>
        {{ data.mapping.companyItem.name }}
        <span class="sub mono">{{ data.mapping.companyItem.itemCode }}</span>
      </dd>
    </div>
    <div>
      <dt>價格變更</dt>
      <dd>
        <table class="price-table">
          <thead>
            <tr>
              <th scope="col">計價單位</th>
              <th scope="col" class="num">目前價格（未稅）</th>
              <th scope="col" class="num">送審價格（未稅）</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>{{ unitLabel(units, data.price.pricingUnit) }}</td>
              <td class="num mono muted">
                {{ data.current ? formatMoney(data.current.unitPriceExcludingTax) : '—' }}
              </td>
              <td class="num mono new-price">
                {{ formatMoney(data.price.unitPriceExcludingTax) }}
              </td>
            </tr>
          </tbody>
        </table>
        <!-- 有目前價格時，後端會提示「核准後將取代目前價格」，由核准頁顯示 -->
        <p v-if="!data.current" class="note">此計價單位尚無生效價格。</p>
      </dd>
    </div>
  </dl>
</template>

<style scoped>
.fields {
  display: flex;
  flex-direction: column;
  gap: 16px;
  margin: 0;
  padding: 18px 24px 4px;
}

.fields dt {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--ink-3);
}

.fields dd {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
}

.sub {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  font-weight: 500;
  color: var(--ink-3);
}

.doc-link {
  color: var(--accent);
  text-decoration: none;
}

.doc-link:hover {
  text-decoration: underline;
}

.price-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 14px;
}

.price-table th {
  padding: 8px 12px;
  border-bottom: 1px solid var(--line-soft);
  background: var(--bg-soft, rgba(105, 176, 172, 0.08));
  font-size: 12px;
  font-weight: 500;
  color: var(--ink-3);
  text-align: left;
}

.price-table td {
  padding: 10px 12px;
  border-bottom: 1px solid var(--line-soft);
}

.price-table .num {
  text-align: right;
}

.muted {
  color: var(--ink-3);
  font-weight: 500;
}

.new-price {
  font-size: 17px;
  font-weight: 700;
}

.note {
  margin-top: 6px;
  font-size: 12.5px;
  font-weight: 400;
  color: var(--ink-3);
}

.state {
  padding: 24px 20px;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}
</style>
