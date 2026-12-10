// 供應商的顯示設定：清單設定、可用操作。

// 清單用的顯示列
export const toSupplierRow = (supplier) => ({
  ...supplier,
  contactText: supplier.contactName || '—',
  phoneText: supplier.phone || '—',
  taxIdText: supplier.taxId || '—',
  emailText: supplier.email || '—',
})

export const suppliersList = {
  title: '供應商名單',
  searchPlaceholder: '編號或名稱',
  primaryAction: '新增供應商',
  statusMap: 'master',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  minTableWidth: '1100px',
  // 點欄位標題排序，由後端排；只開放編號與日期（中文名稱、狀態照代碼排，看不出規則）
  sortPlacement: 'header',
  sortFields: [{ key: 'supplierCode', label: '供應商編號' }],
  defaultSort: { key: 'supplierCode', direction: 'asc' }, // 同後端預設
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
    // 聯絡人、電話各自一欄（後端清單就有），短的欄位固定寬度，名稱和 Email 分配剩下的空間
    { key: 'name', label: '名稱', type: 'text', width: '24%' },
    { key: 'taxIdText', label: '統一編號', type: 'mono', width: '120px' },
    { key: 'contactText', label: '聯絡人', type: 'text', width: '120px' },
    { key: 'phoneText', label: '電話', type: 'mono', width: '150px' },
    { key: 'emailText', label: 'Email', type: 'mono' },
    { key: 'status', label: '狀態', type: 'status', width: '110px' },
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
