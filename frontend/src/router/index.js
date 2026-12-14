import { createRouter, createWebHistory } from 'vue-router'

import { canAccess, findNavigationItem, visibleNavigation } from '@/config/navigation'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuthStore } from '@/stores/auth'

export const LOGIN_PATH = '/login'
export const FORBIDDEN_PATH = '/forbidden'

const BRAND = 'THERMAL ROLL'

/**
 * 路由約定：
 * - 不需登入、也不套用 AppLayout 的畫面（例如登入頁）設定 meta: { public: true }
 * - 需要權限的畫面設定 meta: { navigation: findNavigationItem('畫面編號') }，
 *   路由守衛會依 config/navigation.js 的權限擋下沒有權限的人
 * - meta.title 是瀏覽器分頁標題
 */
const routes = [
  {
    path: LOGIN_PATH,
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登入', public: true },
  },
  {
    // 信中連結：首次設定密碼（啟用）與重設密碼共用，不需登入
    path: '/set-password',
    name: 'setPassword',
    component: () => import('@/views/SetPasswordView.vue'),
    meta: { title: '設定密碼', public: true },
  },
  {
    path: '/',
    component: AppLayout,
    children: [
      // 登入後的第一頁：我的工作台（HOME-01）；系統管理員沒有工作台，改進第一個看得到的頁面
      {
        path: '',
        name: 'home',
        component: () => import('@/views/HomeView.vue'),
        meta: { title: '工作台', navigation: findNavigationItem('HOME-01') },
      },
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/dashboard/DashboardView.vue'),
        meta: { title: '營運分析', navigation: findNavigationItem('ANA-01') },
      },
      {
        path: 'assistant',
        name: 'assistant',
        component: () => import('@/views/assistant/AssistantView.vue'),
        meta: { title: '營運助理', navigation: findNavigationItem('AI-02') },
      },
      {
        path: 'approvals',
        name: 'approvals',
        component: () => import('@/views/approvals/ApprovalListView.vue'),
        meta: { title: '核准作業', navigation: findNavigationItem('APR-01') },
      },
      {
        // 送審通知信「前往核准」的連結（/approvals/{申請編號}）：查出申請的資料後轉到資料頁核准
        path: 'approvals/:id(\\d+)',
        name: 'approvalRequest',
        component: () => import('@/views/approvals/ApprovalTargetRedirectView.vue'),
        meta: { title: '前往申請資料', navigation: findNavigationItem('APR-01') },
      },
      {
        // 核准結果通知信的連結，轉到對應的詳情頁；送審者不一定有核准權限，所以不綁核准作業的權限
        path: 'approval-targets/:type([A-Z_]+)/:id(\\d+)',
        name: 'approvalTarget',
        component: () => import('@/views/approvals/ApprovalTargetRedirectView.vue'),
        meta: { title: '前往申請資料' },
      },
      {
        path: 'customers',
        name: 'customers',
        component: () => import('@/views/customers/CustomerListView.vue'),
        meta: { title: '客戶清單', navigation: findNavigationItem('MDM-01') },
      },
      {
        path: 'customers/:id(\\d+)',
        name: 'customerDetail',
        component: () => import('@/views/customers/CustomerDetailView.vue'),
        meta: { title: '客戶詳情', navigation: findNavigationItem('MDM-01') },
      },
      {
        path: 'customer-item-mappings',
        name: 'customerItemMappings',
        component: () => import('@/views/customerItemMappings/CustomerItemMappingListView.vue'),
        meta: { title: '客戶料號與價格', navigation: findNavigationItem('MDM-03') },
      },
      {
        path: 'customer-item-mappings/:id(\\d+)',
        name: 'customerItemMappingDetail',
        component: () => import('@/views/customerItemMappings/CustomerItemMappingDetailView.vue'),
        meta: { title: '客戶料號詳情', navigation: findNavigationItem('MDM-03') },
      },
      {
        path: 'company-items',
        name: 'companyItems',
        component: () => import('@/views/companyItems/CompanyItemListView.vue'),
        meta: { title: '商品清單', navigation: findNavigationItem('MDM-02') },
      },
      {
        path: 'company-items/:id(\\d+)',
        name: 'companyItemDetail',
        component: () => import('@/views/companyItems/CompanyItemDetailView.vue'),
        meta: { title: '商品詳情', navigation: findNavigationItem('MDM-02') },
      },
      {
        path: 'suppliers',
        name: 'suppliers',
        component: () => import('@/views/suppliers/SupplierListView.vue'),
        meta: { title: '供應商名單', navigation: findNavigationItem('MDM-04') },
      },
      {
        path: 'suppliers/:id(\\d+)',
        name: 'supplierDetail',
        component: () => import('@/views/suppliers/SupplierDetailView.vue'),
        meta: { title: '供應商詳情', navigation: findNavigationItem('MDM-04') },
      },
      {
        path: 'sales-orders',
        name: 'salesOrders',
        component: () => import('@/views/salesOrders/SalesOrderListView.vue'),
        meta: { title: '銷售訂單', navigation: findNavigationItem('SAL-01') },
      },
      {
        path: 'sales-orders/:id(\\d+)',
        name: 'salesOrderDetail',
        component: () => import('@/views/salesOrders/SalesOrderDetailView.vue'),
        meta: { title: '訂單詳情', navigation: findNavigationItem('SAL-01') },
      },
      {
        path: 'purchase-orders',
        name: 'purchaseOrders',
        component: () => import('@/views/purchaseOrders/PurchaseOrderListView.vue'),
        meta: { title: '採購管理', navigation: findNavigationItem('PUR-01') },
      },
      {
        path: 'purchase-demands',
        name: 'purchaseDemands',
        component: () => import('@/views/purchaseOrders/PurchaseDemandView.vue'),
        meta: { title: '採購需求', navigation: findNavigationItem('PUR-01-DEMAND') },
      },
      {
        path: 'purchase-orders/:id(\\d+)',
        name: 'purchaseOrderDetail',
        component: () => import('@/views/purchaseOrders/PurchaseOrderDetailView.vue'),
        meta: { title: '採購單詳情', navigation: findNavigationItem('PUR-01') },
      },
      {
        path: 'receiving',
        name: 'receiving',
        component: () => import('@/views/goodsReceipts/ReceivingView.vue'),
        meta: { title: '待收貨', navigation: findNavigationItem('WH-01') },
      },
      {
        path: 'goods-receipts',
        name: 'goodsReceipts',
        component: () => import('@/views/goodsReceipts/GoodsReceiptListView.vue'),
        meta: { title: '收貨單', navigation: findNavigationItem('WH-01') },
      },
      {
        path: 'goods-receipts/:id(\\d+)',
        name: 'goodsReceiptDetail',
        component: () => import('@/views/goodsReceipts/GoodsReceiptDetailView.vue'),
        meta: { title: '收貨單詳情', navigation: findNavigationItem('WH-01') },
      },
      {
        path: 'inventory',
        name: 'inventory',
        component: () => import('@/views/inventory/InventoryListView.vue'),
        meta: { title: '庫存查詢', navigation: findNavigationItem('WH-02') },
      },
      {
        path: 'inventory/:id(\\d+)',
        name: 'inventoryItem',
        component: () => import('@/views/inventory/InventoryItemView.vue'),
        meta: { title: '商品庫存', navigation: findNavigationItem('WH-02') },
      },
      {
        path: 'delivery-orders',
        name: 'deliveryOrders',
        component: () => import('@/views/deliveryOrders/DeliveryOrderListView.vue'),
        meta: { title: '出貨單', navigation: findNavigationItem('WH-03') },
      },
      {
        path: 'delivery-orders/:id(\\d+)',
        name: 'deliveryOrderDetail',
        component: () => import('@/views/deliveryOrders/DeliveryOrderDetailView.vue'),
        meta: { title: '出貨單詳情', navigation: findNavigationItem('WH-03') },
      },
      {
        path: 'receivables',
        name: 'receivables',
        component: () => import('@/views/receivables/ReceivableListView.vue'),
        meta: { title: '應收帳款', navigation: findNavigationItem('FIN-01') },
      },
      {
        path: 'receivables/:id(\\d+)',
        name: 'receivableDetail',
        component: () => import('@/views/receivables/ReceivableDetailView.vue'),
        meta: { title: '應收帳款詳情', navigation: findNavigationItem('FIN-01') },
      },
      {
        path: 'payments',
        name: 'payments',
        component: () => import('@/views/payments/PaymentListView.vue'),
        meta: { title: '收款單', navigation: findNavigationItem('FIN-02') },
      },
      {
        path: 'payments/:id(\\d+)',
        name: 'paymentDetail',
        component: () => import('@/views/payments/PaymentDetailView.vue'),
        meta: { title: '收款單詳情', navigation: findNavigationItem('FIN-02') },
      },
      {
        path: 'admin/users',
        name: 'users',
        component: () => import('@/views/users/UserListView.vue'),
        meta: { title: '使用者與權限', navigation: findNavigationItem('ADM-01') },
      },
      {
        path: 'admin/users/:id(\\d+)',
        name: 'userDetail',
        component: () => import('@/views/users/UserDetailView.vue'),
        meta: { title: '使用者詳情', navigation: findNavigationItem('ADM-01') },
      },
      {
        path: FORBIDDEN_PATH.slice(1),
        name: 'forbidden',
        component: () => import('@/views/ForbiddenView.vue'),
        meta: { title: '沒有權限' },
      },
      {
        path: ':pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/views/NotFoundView.vue'),
        meta: { title: '找不到頁面' },
      },
    ],
  },
]

const router = createRouter({
  // History Mode：部署時 CloudFront 需對前端路徑回傳 index.html（13 號）
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

// 前端只擋「看不到的頁面」，API 仍會由後端重新檢查權限
router.beforeEach((to) => {
  const authStore = useAuthStore()

  if (to.path === LOGIN_PATH) {
    return authStore.isLoggedIn ? '/' : true
  }

  if (to.meta.public) {
    return true
  }

  if (!authStore.isLoggedIn) {
    return { path: LOGIN_PATH, query: to.fullPath === '/' ? {} : { redirect: to.fullPath } }
  }

  const item = to.meta.navigation
  if (item && !canAccess(item, authStore)) {
    // 首頁看不到工作台時（系統管理員），改進選單裡第一個看得到的頁面
    const first = to.name === 'home' ? visibleNavigation(authStore)[0] : null
    if (first) return first.to ?? first.children[0].to
    return FORBIDDEN_PATH
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title}｜${BRAND}` : BRAND
})

export default router
