// 供應商的顯示設定：清單設定、可用操作。

// 清單用的顯示列
export const toSupplierRow = (supplier) => ({
  ...supplier,
  contact: [supplier.contactName, supplier.phone].filter(Boolean).join('・') || '—',
  taxIdText: supplier.taxId || '—',
  emailText: supplier.email || '—',
})

export const suppliersList = {
  title: '供應商名單',
  description: '建立供應商資料、送審，以及啟用或停用供應商。',
  searchPlaceholder: '編號或名稱',
  primaryAction: '新增供應商',
  statusMap: 'master',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  minTableWidth: '1100px',
  tabs: [
    { label: '全部' },
    { label: '啟用', status: 'ACTIVE', groupStart: true },
    { label: '停用', status: 'INACTIVE' },
    { label: '草稿', status: 'DRAFT', groupStart: true },
    { label: '待核准', status: 'PENDING_APPROVAL' },
    { label: '已退回', status: 'RETURNED' },
  ],
  columns: [
    { key: 'supplierCode', label: '供應商編號', type: 'doc', width: '160px' },
    { key: 'name', label: '名稱', type: 'text', sub: 'contact', width: '28%' },
    { key: 'taxIdText', label: '統編', type: 'mono', width: '120px' },
    { key: 'emailText', label: 'Email', type: 'mono' },
    { key: 'status', label: '狀態', type: 'status', width: '100px' },
  ],
  rowLink: (row) => ({ name: 'supplierDetail', params: { id: row.id } }),
}

/**
 * 供應商在目前狀態下、目前使用者能做哪些操作（MDM-04）。清單每一列的操作按鈕和詳情頁共用。
 * 依後端規則：草稿與退回可改全部欄位、可送審；啟用中只能改聯絡資料、可停用；
 * 停用中可重新啟用；待核准期間不能改。
 */
export function supplierActions(supplier, authStore) {
  if (!supplier) return {}
  const status = supplier.status
  const can = (permission) => authStore.hasPermission(permission)
  return {
    edit: ['DRAFT', 'RETURNED', 'ACTIVE'].includes(status) && can('SUPPLIER_UPDATE'),
    submit: ['DRAFT', 'RETURNED'].includes(status) && can('SUPPLIER_SUBMIT'),
    deactivate: status === 'ACTIVE' && can('SUPPLIER_STATUS_MANAGE'),
    activate: status === 'INACTIVE' && can('SUPPLIER_STATUS_MANAGE'),
    // 待核准時採購主管在詳情頁直接核准或退回（不能核准自己的，後端會擋）
    review: status === 'PENDING_APPROVAL' && can('SUPPLIER_APPROVE'),
  }
}

// 清單每一列的操作按鈕
export function supplierMenuItems(supplier, authStore) {
  const actions = supplierActions(supplier, authStore)
  return [
    actions.edit && { key: 'edit', label: '編輯', icon: 'edit' },
    actions.submit && {
      key: 'submit',
      label: supplier.status === 'RETURNED' ? '重新送審' : '送審',
      icon: 'send',
    },
    actions.activate && { key: 'activate', label: '重新啟用', icon: 'play' },
    actions.deactivate && { key: 'deactivate', label: '停用', icon: 'pause', danger: true },
  ].filter(Boolean)
}
