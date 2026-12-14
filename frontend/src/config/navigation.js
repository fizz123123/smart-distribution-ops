import { ANALYTICS_PERMISSIONS, SUMMARY_PERMISSIONS } from './analytics'

/**
 * 側邊選單。只放已經串好後端的頁面；之後完成一個畫面就加一項。
 * screen：畫面編號，對應 12 號文件第 3 節，也是 findNavigationItem 的查詢鍵
 * icon：AppIcon 的名稱
 * permission：有這個權限才看得到；anyPermissions：有其中一個權限就看得到；allPermissions：每個權限都要有；
 * approval：有任何核准權限才看得到；operational：有帳號管理以外的權限才看得到；都沒寫代表所有人可見
 * children：有子選單的模組，例如 { label, icon, children: [{ label, to, screen, permission }] }
 * 路由的 meta.navigation 使用這裡的項目，選單與路由守衛才會依同一份權限判斷。
 */

// 系統管理員只有帳號管理的權限，工作台沒有任何營運工作，所以不顯示工作台
const ACCOUNT_PERMISSIONS = ['USER_MANAGE', 'USER_ROLE_MANAGE', 'USER_PERMISSION_MANAGE']

export const navigation = [
  { label: '工作台', icon: 'home', to: '/', screen: 'HOME-01', operational: true },
  {
    // 有任何一個分析或營運摘要權限就看得到；頁面裡的分頁籤再依各自的權限顯示（營運總覽只有營運主管）
    label: '營運分析',
    icon: 'chart',
    to: '/dashboard',
    screen: 'ANA-01',
    anyPermissions: [...ANALYTICS_PERMISSIONS, ...SUMMARY_PERMISSIONS],
  },
  {
    // 營運主管與業務、採購、財務主管可以使用；對話只有提問者自己看得到
    label: '營運助理',
    icon: 'headset',
    to: '/assistant',
    screen: 'AI-02',
    permission: 'AI_ASSISTANT_USE',
  },
  { label: '核准作業', icon: 'check', to: '/approvals', screen: 'APR-01', approval: true },
  {
    label: '客戶管理',
    icon: 'user',
    children: [
      { label: '客戶', to: '/customers', screen: 'MDM-01', permission: 'CUSTOMER_VIEW' },
      {
        label: '客戶料號與價格',
        to: '/customer-item-mappings',
        screen: 'MDM-03',
        permission: 'CUSTOMER_ITEM_MAPPING_VIEW',
      },
    ],
  },
  {
    label: '商品清單',
    icon: 'tag',
    to: '/company-items',
    screen: 'MDM-02',
    permission: 'COMPANY_ITEM_VIEW',
  },
  {
    label: '供應商名單',
    icon: 'factory',
    to: '/suppliers',
    screen: 'MDM-04',
    permission: 'SUPPLIER_VIEW',
  },
  { label: '銷售訂單', icon: 'doc', to: '/sales-orders', screen: 'SAL-01', permission: 'SO_VIEW' },
  {
    // 採購需求：已核准訂單的尚待規劃，勾選後依供應商批次轉成採購單草稿；文件沒有畫面編號，歸在 PUR-01 的採購規劃。
    // 放在採購單上面：先看要買什麼，再處理採購單
    label: '採購管理',
    icon: 'cart',
    children: [
      {
        label: '採購需求',
        to: '/purchase-demands',
        screen: 'PUR-01-DEMAND',
        // 資料來自已核准的銷售訂單（後端要 SO_VIEW），放在採購管理底下，所以兩個都要有
        allPermissions: ['SO_VIEW', 'PO_VIEW'],
      },
      { label: '採購單', to: '/purchase-orders', screen: 'PUR-01', permission: 'PO_VIEW' },
    ],
  },
  {
    // 收貨入庫（WH-01）分成兩頁：待收貨只做收貨，收貨單查已過帳的紀錄；兩頁權限相同
    label: '庫存管理',
    icon: 'box',
    children: [
      { label: '庫存查詢', to: '/inventory', screen: 'WH-02', permission: 'INVENTORY_VIEW' },
      { label: '待收貨', to: '/receiving', screen: 'WH-01', permission: 'GOODS_RECEIPT_VIEW' },
      {
        label: '收貨單',
        to: '/goods-receipts',
        screen: 'WH-01',
        permission: 'GOODS_RECEIPT_VIEW',
      },
    ],
  },
  {
    label: '出貨單',
    icon: 'truck',
    to: '/delivery-orders',
    screen: 'WH-03',
    permission: 'DO_VIEW',
  },
  {
    // 帳款管理分成兩頁：應收帳款看狀態、確認、更正發票；收款單登錄收款與作廢（FIN-01、FIN-02）
    label: '帳款管理',
    icon: 'coin',
    children: [
      { label: '應收帳款', to: '/receivables', screen: 'FIN-01', permission: 'RECEIVABLE_VIEW' },
      { label: '收款單', to: '/payments', screen: 'FIN-02', permission: 'PAYMENT_VIEW' },
    ],
  },
  {
    label: '使用者與權限',
    icon: 'gear',
    to: '/admin/users',
    screen: 'ADM-01',
    permission: 'USER_MANAGE',
  },
]

export function canAccess(item, authStore) {
  if (item.approval) {
    return authStore.canApprove
  }
  if (item.operational) {
    return (authStore.user?.permissions ?? []).some((p) => !ACCOUNT_PERMISSIONS.includes(p))
  }
  if (item.anyPermissions) {
    return item.anyPermissions.some((permission) => authStore.hasPermission(permission))
  }
  if (item.allPermissions) {
    return item.allPermissions.every((permission) => authStore.hasPermission(permission))
  }
  if (item.permission) {
    return authStore.hasPermission(item.permission)
  }
  return true
}

// 依權限過濾選單；子選單全部看不到時，整個模組也不顯示
export function visibleNavigation(authStore) {
  return navigation
    .map((item) =>
      item.children
        ? { ...item, children: item.children.filter((child) => canAccess(child, authStore)) }
        : item,
    )
    .filter((item) => (item.children ? item.children.length > 0 : canAccess(item, authStore)))
}

export function findNavigationItem(screen) {
  return navigation
    .flatMap((item) => item.children ?? [item])
    .find((item) => item.screen === screen)
}
