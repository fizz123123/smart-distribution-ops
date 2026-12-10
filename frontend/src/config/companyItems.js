// 商品（公司料號）的顯示設定：清單設定、表單文字。
import { formatDate, formatMoney } from '@/utils/format'

// 單位代碼 → 中文名稱（單位清單由 GET /units 取得）
export const unitLabel = (units, code) => units?.find((u) => u.code === code)?.name ?? code ?? '—'

// 清單用的顯示列；後端清單只給基準單位代碼，由畫面換成中文
export const toCompanyItemRow = (item, units) => ({
  ...item,
  baseUnitText: unitLabel(units, item.baseUnit),
})

export const companyItemsList = {
  title: '商品清單',
  searchPlaceholder: '公司料號或品名',
  primaryAction: '新增商品',
  statusMap: 'master',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 新版面（ListPage 的 config.modern）：底線分頁籤、表格在卡片裡捲動；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  minTableWidth: '900px',
  // 點欄位標題排序，由後端排；只開放編號與日期（中文名稱、狀態照代碼排，看不出規則）
  sortPlacement: 'header',
  sortFields: [{ key: 'itemCode', label: '公司料號' }],
  defaultSort: { key: 'itemCode', direction: 'asc' }, // 同後端預設
  tabs: [
    { label: '全部' },
    { label: '啟用', status: 'ACTIVE', groupStart: true },
    { label: '停用', status: 'INACTIVE' },
    { label: '草稿', status: 'DRAFT', groupStart: true },
    { label: '待核准', status: 'PENDING_APPROVAL' },
    { label: '已退回', status: 'RETURNED' },
  ],
  columns: [
    // 單位緊接在品名後面、字靠右；多出來的寬度給最後的狀態欄（標籤靠右，位置和其他清單一樣）
    { key: 'itemCode', label: '公司料號', type: 'doc', width: '160px' },
    { key: 'name', label: '品名', type: 'text', width: '300px' },
    { key: 'baseUnitText', label: '庫存基準單位', type: 'text', align: 'right', width: '120px' },
    // width: 'auto' 蓋掉清單元件給狀態欄的預設 96px，這一欄才會拿剩下的寬度
    { key: 'status', label: '狀態', type: 'status', width: 'auto' },
  ],
  rowLink: (row) => ({ name: 'companyItemDetail', params: { id: row.id } }),
}

// 數量顯示：最多 3 位小數，去掉多餘的 0
export const formatFactor = (value) =>
  value === null || value === undefined
    ? '—'
    : Number(value).toLocaleString('en-US', { maximumFractionDigits: 3 })

// 偏好供應商的顯示文字（詳情才有供應商代碼與名稱）
export const preferredSupplierText = (item) =>
  item?.preferredSupplier
    ? `${item.preferredSupplier.supplierCode} ${item.preferredSupplier.name}`
    : '未設定'

// 單位換算表單的一列：1 個 unit ＝ factor 個庫存基準單位
export const emptyConversion = () => ({ unit: '', factor: undefined })

/**
 * 單位換算送出前的檢查（後端仍會再驗證一次）。全部通過回傳空字串，否則回傳第一個錯誤。
 * 規則：單位必填、不可等於庫存基準單位、不可重複；倍率大於 0、最多 3 位小數。
 */
export function conversionError(rows, baseUnit) {
  const seen = new Set()
  for (const row of rows) {
    if (!row.unit) return '請選擇換算單位'
    if (row.unit === baseUnit) return '換算單位不可與庫存基準單位相同'
    if (seen.has(row.unit)) return '同一個單位僅能設定一次'
    seen.add(row.unit)
    if (!(Number(row.factor) > 0)) return '換算數量必須大於 0'
    if ((String(row.factor).split('.')[1]?.length ?? 0) > 3) return '換算數量最多 3 位小數'
  }
  return ''
}

export const conversionPayload = (rows) =>
  rows.map((row) => ({ unit: row.unit, factor: Number(row.factor) }))

/**
 * 商品在目前狀態下、目前使用者能做哪些操作（MDM-02）。清單每一列的操作按鈕和詳情頁共用。
 * 依後端規則：草稿與退回可改料號、品名、基準單位並送審；啟用中鎖定這三項，但可改單位換算、可停用；
 * 待核准與停用期間不能改單位換算；停用中可重新啟用。安全庫存不限狀態，只看權限（採購主管）。
 * 偏好供應商和單位換算一樣，啟用中也能直接改（後端寫入異動紀錄）；要能查看供應商才選得到。
 */
export function companyItemActions(item, authStore) {
  if (!item) return {}
  const status = item.status
  const can = (permission) => authStore.hasPermission(permission)
  return {
    edit: ['DRAFT', 'RETURNED'].includes(status) && can('COMPANY_ITEM_UPDATE'),
    editConversions: ['DRAFT', 'RETURNED', 'ACTIVE'].includes(status) && can('COMPANY_ITEM_UPDATE'),
    editSupplier:
      ['DRAFT', 'RETURNED', 'ACTIVE'].includes(status) &&
      can('COMPANY_ITEM_UPDATE') &&
      can('SUPPLIER_VIEW'),
    submit: ['DRAFT', 'RETURNED'].includes(status) && can('COMPANY_ITEM_SUBMIT'),
    deactivate: status === 'ACTIVE' && can('COMPANY_ITEM_STATUS_MANAGE'),
    activate: status === 'INACTIVE' && can('COMPANY_ITEM_STATUS_MANAGE'),
    safetyStock: can('INVENTORY_POLICY_MANAGE'),
    // 標準售價由業務新增（送業務主管覆核），商品要啟用中才能設定（後端 STANDARD_PRICE_ITEM_INACTIVE）
    addStandardPrice: status === 'ACTIVE' && can('STANDARD_PRICE_CREATE'),
    // 撤銷錯誤的標準售價（業務主管），和客戶價格一樣只撤銷生效中的版本
    revokeStandardPrice: can('STANDARD_PRICE_REVOKE'),
    // 待核准時採購主管在詳情頁直接核准；待覆核的標準售價由業務主管在這頁覆核（不能核准自己的，後端會擋）
    review: status === 'PENDING_APPROVAL' && can('COMPANY_ITEM_APPROVE'),
    reviewStandardPrice: can('STANDARD_PRICE_APPROVE'),
  }
}

// 清單每一列的操作按鈕
export function companyItemMenuItems(item, authStore) {
  const actions = companyItemActions(item, authStore)
  return [
    actions.submit && {
      key: 'submit',
      label: item.status === 'RETURNED' ? '重新送審' : '送審',
      icon: 'send',
    },
    actions.activate && { key: 'activate', label: '重新啟用', icon: 'play' },
    actions.deactivate && { key: 'deactivate', label: '停用', icon: 'pause', danger: true },
  ].filter(Boolean)
}

// 標準售價，例如「NT$ 120.00 / 支」
export const standardPriceText = (price, units) =>
  `NT$ ${formatMoney(price.unitPriceExcludingTax)} / ${unitLabel(units, price.pricingUnit)}`

// 未稅單價：大於 0、最多 2 位小數（後端 CreateStandardPriceRequest 仍會再驗證）
export const isValidUnitPrice = (value) =>
  Number(value) > 0 && (String(value).split('.')[1]?.length ?? 0) <= 2

// 送審中價格的生效期間：生效日可能還沒決定（不填＝核准當日），例如「核准當日生效」「2026-12-01 起，至 2026-12-31」
export const requestedPeriodText = (price) =>
  `${price.effectiveFrom ? `${formatDate(price.effectiveFrom)} 起` : '核准當日生效'}${
    price.effectiveTo ? `，至 ${formatDate(price.effectiveTo)}` : ''
  }`
