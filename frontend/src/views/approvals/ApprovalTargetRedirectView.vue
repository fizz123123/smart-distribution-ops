<script setup>
import { ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { fetchApproval } from '@/api/approvals'
import { fetchCustomerPrice } from '@/api/customerPrices'
import { fetchSalesOrderCancellation } from '@/api/salesOrderCancellations'
import { fetchStandardPrice } from '@/api/standardPrices'
import { targetRoute, targetTypeLabel } from '@/config/approvals'

// 通知信與核准作業清單的轉址頁（後端 ApprovalMailService）：
// - 核准結果信：/approval-targets/{類型}/{編號}
// - 送審信「前往核准」：/approvals/{申請編號}，先查出申請的類型與資料編號（需要核准權限）
// 依類型轉到對應的詳情頁；沒有自己詳情頁的類型，先查出它所屬的資料再轉過去：
// 客戶價格 → 客戶料號詳情；標準售價 → 商品詳情；餘量取消 → 銷售訂單詳情。
// 核准作業清單也經過這裡，讓主管直接到資料頁核准。
// 用 replace 轉頁，按上一頁不會再回到這裡。權限由詳情頁的路由守衛判斷。
const route = useRoute()
const router = useRouter()

const message = ref('')

const lookups = {
  CUSTOMER_PRICE: async (id) => {
    const price = await fetchCustomerPrice(id)
    return { name: 'customerItemMappingDetail', params: { id: price.customerItemMappingId } }
  },
  STANDARD_PRICE: async (id) => {
    const price = await fetchStandardPrice(id)
    return { name: 'companyItemDetail', params: { id: price.companyItemId } }
  },
  SO_CANCELLATION: async (id) => {
    const cancellation = await fetchSalesOrderCancellation(id)
    return { name: 'salesOrderDetail', params: { id: cancellation.salesOrderId } }
  },
}

// 已經在這一頁時再點另一個通知連結，元件會重用，所以看網址變化而不是只在掛載時跑一次
async function go() {
  if (route.name !== 'approvalTarget' && route.name !== 'approvalRequest') return
  message.value = ''
  try {
    let type = route.params.type
    let id = Number(route.params.id)
    if (route.name === 'approvalRequest') {
      const { request } = await fetchApproval(id)
      type = request.targetType
      id = request.targetId
    }
    const target = targetRoute(type, id) ?? (await lookups[type]?.(id))
    if (target) {
      router.replace(target)
      return
    }
    message.value = `「${targetTypeLabel(type)}」目前還沒有可以查看的畫面。`
  } catch (e) {
    message.value = e.message
  }
}

watch(() => route.fullPath, go, { immediate: true })
</script>

<template>
  <p v-if="!message" class="card state">正在前往申請的資料…</p>
  <section v-else class="card notice" role="alert">
    <h1>無法開啟這筆資料</h1>
    <p class="sub">{{ message }}</p>
    <RouterLink to="/" class="btn btn-primary">回到工作台</RouterLink>
  </section>
</template>

<style scoped>
.state {
  padding: 32px 14px;
  text-align: center;
  color: var(--ink-3);
}

.notice {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 32px;
}

h1 {
  font-size: 22px;
  color: var(--accent-strong);
}
</style>
