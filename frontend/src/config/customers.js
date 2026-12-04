// 客戶的顯示設定：付款條件中文、清單設定。

// 付款條件（後端 PaymentTerm）。新客戶預設 DUE_0，只有財務主管能修改
export const paymentTermOptions = [
  { value: 'DUE_0', label: '現結' },
  { value: 'NET_30', label: '30 天' },
  { value: 'NET_60', label: '60 天' },
]

export const paymentTermLabel = (code) =>
  paymentTermOptions.find((o) => o.value === code)?.label ?? code

// 清單用的顯示列
export const toCustomerRow = (customer) => ({
  ...customer,
  contactText: customer.contactName || '—',
  phoneText: customer.phone || '—',
  taxIdText: customer.taxId || '—',
  addressText: customer.address || '—',
})

export const customersList = {
  title: '客戶清單',
  description: '建立客戶資料、送審，以及啟用或停用客戶。',
  searchPlaceholder: '編號或名稱',
  primaryAction: '新增客戶',
  statusMap: 'master',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 新版面（ListPage 的 config.modern）：底線分頁籤、卡片撐滿畫面高度；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  minTableWidth: '1100px',
  // 點「客戶編號」欄位標題切換遞增、遞減，由後端排序（後端預設也是客戶編號遞增）
  sortPlacement: 'header',
  sortFields: [{ key: 'customerCode', label: '客戶編號' }],
  defaultSort: { key: 'customerCode', direction: 'asc' },
  tabs: [
    { label: '全部' },
    { label: '啟用', status: 'ACTIVE', groupStart: true },
    { label: '停用', status: 'INACTIVE' },
    { label: '草稿', status: 'DRAFT', groupStart: true },
    { label: '待核准', status: 'PENDING_APPROVAL' },
    { label: '已退回', status: 'RETURNED' },
  ],
  columns: [
    { key: 'customerCode', label: '客戶編號', type: 'mono', width: '136px' },
    { key: 'name', label: '客戶名稱', type: 'doc', plainFont: true, width: '19%' },
    { key: 'contactText', label: '聯絡人', type: 'text', width: '100px' },
    { key: 'phoneText', label: '電話', type: 'mono', width: '136px' },
    { key: 'taxIdText', label: '統編', type: 'mono', width: '100px' },
    { key: 'addressText', label: '地址', type: 'text' },
    { key: 'status', label: '狀態', type: 'status', width: '96px' },
  ],
  rowLink: (row) => ({ name: 'customerDetail', params: { id: row.id } }),
}

/**
 * 客戶在目前狀態下、目前使用者能做哪些操作（MDM-01）。清單每一列的操作按鈕和詳情頁共用。
 * 依後端規則：草稿與退回可改全部欄位、可送審；啟用中只能改聯絡資料、可停用；
 * 停用中可重新啟用；待核准期間不能改。付款條件不限狀態，只看權限。
 */
export function customerActions(customer, authStore) {
  if (!customer) return {}
  const status = customer.status
  const can = (permission) => authStore.hasPermission(permission)
  return {
    edit: ['DRAFT', 'RETURNED', 'ACTIVE'].includes(status) && can('CUSTOMER_UPDATE'),
    submit: ['DRAFT', 'RETURNED'].includes(status) && can('CUSTOMER_SUBMIT'),
    deactivate: status === 'ACTIVE' && can('CUSTOMER_STATUS_MANAGE'),
    activate: status === 'INACTIVE' && can('CUSTOMER_STATUS_MANAGE'),
    paymentTerm: can('CUSTOMER_PAYMENT_TERM_MANAGE'),
    // 待核准時，業務主管在詳情頁直接核准或退回（不能核准自己的，後端會擋）
    review: status === 'PENDING_APPROVAL' && can('CUSTOMER_APPROVE'),
  }
}

// 清單每一列的操作按鈕
export function customerMenuItems(customer, authStore) {
  const actions = customerActions(customer, authStore)
  return [
    actions.edit && { key: 'edit', label: '編輯', icon: 'edit' },
    actions.submit && {
      key: 'submit',
      label: customer.status === 'RETURNED' ? '重新送審' : '送審',
      icon: 'send',
    },
    actions.activate && { key: 'activate', label: '重新啟用', icon: 'play' },
    actions.deactivate && { key: 'deactivate', label: '停用', icon: 'pause', danger: true },
  ].filter(Boolean)
}
