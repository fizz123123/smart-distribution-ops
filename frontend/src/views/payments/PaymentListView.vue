<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

import { fetchCustomers } from '@/api/customers'
import { fetchPayments } from '@/api/payments'
import ListPage from '@/components/ListPage.vue'
import PaymentFormDialog from '@/components/payments/PaymentFormDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { paymentsList, toPaymentRow } from '@/config/payments'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 收款單清單（FIN-02）：GET /api/v1/payments。
// 分頁、搜尋（後端比對收款編號、參考號碼）、狀態篩選與排序都交給後端。
// ［登錄收款］選客戶、勾要沖銷的應收；登錄成功後進入這張收款單的詳情。
const router = useRouter()
const authStore = useAuthStore()
const formDialog = ref(null)

// 沒有收款權限的人不顯示［登錄收款］按鈕
const config = {
  ...paymentsList,
  primaryAction: authStore.hasPermission('PAYMENT_CONFIRM') ? paymentsList.primaryAction : null,
}

async function loadPayments(params) {
  const page = await fetchPayments(params)
  return { ...page, content: page.content.map(toPaymentRow) }
}

// 登錄收款的客戶選項：啟用與停用的客戶（停用前出貨的應收仍要收款）
const { data: customerPages } = useAsync(() =>
  Promise.all([
    fetchCustomers({ status: 'ACTIVE', page: 0, size: 100 }),
    fetchCustomers({ status: 'INACTIVE', page: 0, size: 100 }),
  ]),
)
const customers = computed(() => (customerPages.value ?? []).flatMap((page) => page.content))

function handleSaved(saved) {
  notify.success(`${saved.paymentNumber} 已登錄收款`)
  router.push({ name: 'paymentDetail', params: { id: saved.id } })
}
</script>

<template>
  <ListPage :config="config" :load="loadPayments" @primary="formDialog.open()" />
  <PaymentFormDialog ref="formDialog" :customers="customers" @saved="handleSaved" />
</template>
