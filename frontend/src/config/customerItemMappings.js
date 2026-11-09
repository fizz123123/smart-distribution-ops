// 客戶料號與價格的顯示設定：清單設定、價格欄位、可用操作。
import { formatFactor, unitLabel } from '@/config/companyItems'
import { by } from '@/utils/filters'
import { formatMoney } from '@/utils/format'

// 價格文字，例如「捲 118.00」
export const priceText = (price, units) =>
  `${unitLabel(units, price.pricingUnit)} ${formatMoney(price.unitPriceExcludingTax)}`

/**
 * 清單「價格審核」欄：依這筆客戶料號的所有價格算出（代碼見 status.js 的 price）。
 * 客戶料號未啟用時不顯示；沒有生效價格時紅色提醒，因為訂單送審一定要引用生效中的價格。
 */
export function priceReviewOf(mapping, prices) {
  if (mapping.status !== 'ACTIVE') return 'INACTIVE_MAPPING'
  const hasActive = prices.some((p) => p.status === 'ACTIVE')
  const hasPending = prices.some((p) => p.status === 'PENDING_REVIEW')
  if (!hasActive) return hasPending ? 'PENDING_REVIEW' : 'NONE'
  return hasPending ? 'ACTIVE_WITH_PENDING' : 'ACTIVE'
}

// 清單用的顯示列：一個計價單位一列，還沒有價格時也佔一列（搜尋只比對字串欄位，所以把客戶與公司料號攤平）
export const toMappingRows = (mapping, prices, units) => {
  const base = {
    ...mapping,
    customerName: mapping.customer.name,
    customerCode: mapping.customer.customerCode,
    itemCode: mapping.companyItem.itemCode,
    itemName: mapping.companyItem.name,
  }
  const own = prices.filter((p) => p.customerItemMappingId === mapping.id)
  const unitCodes = [...new Set(own.map((p) => p.pricingUnit))]
  if (!unitCodes.length) {
    return [{ ...base, unit: '—', unitPrice: null, priceReview: priceReviewOf(mapping, own) }]
  }
  return unitCodes.map((pricingUnit) => {
    const sameUnit = own.filter((p) => p.pricingUnit === pricingUnit)
    return {
      ...base,
      pricingUnit,
      unit: unitLabel(units, pricingUnit),
      unitPrice: sameUnit.find((p) => p.status === 'ACTIVE')?.unitPriceExcludingTax ?? null,
      priceReview: priceReviewOf(mapping, sameUnit),
    }
  })
}

export const customerItemMappingsList = {
  title: '客戶料號與價格',
  description: '建立客戶料號與公司料號的對應，啟用後再設定價格；都要經業務主管核准。',
  searchPlaceholder: '客戶、客戶料號、公司料號或品名',
  primaryAction: '新增客戶料號',
  statusMap: 'master',
  tabs: [
    { label: '啟用', filter: by('status', 'ACTIVE') },
    { label: '停用', filter: by('status', 'INACTIVE') },
    { label: '草稿', filter: by('status', 'DRAFT'), groupStart: true },
    { label: '待核准', filter: by('status', 'PENDING_APPROVAL') },
    { label: '已退回', filter: by('status', 'RETURNED') },
    { label: '全部', groupStart: true },
  ],
  columns: [
    { key: 'customerItemCode', label: '客戶料號', type: 'doc' },
    { key: 'itemCode', label: '公司料號・品名', type: 'text', sub: 'itemName' },
    { key: 'customerName', label: '客戶', type: 'text', sub: 'customerCode' },
    { key: 'unit', label: '單位', type: 'text', width: '8%' },
    { key: 'unitPrice', label: '未稅單價', type: 'money', width: '11%' },
    { key: 'priceReview', label: '價格審核', type: 'status', map: 'price' },
    { key: 'status', label: '狀態', type: 'status' },
  ],
  rowKey: (row) => `${row.id}-${row.pricingUnit ?? ''}`,
  rowLink: (row) => ({ name: 'customerItemMappingDetail', params: { id: row.id } }),
}

/**
 * 可選的計價單位：庫存基準單位＋已設定換算的單位（後端 CUSTOMER_PRICE_UNIT_INVALID）。
 * hint 是換算說明，例如「1 箱＝10 捲」。
 * @param {object} item 公司料號詳情（含 unitConversions）
 */
export function pricingUnitOptions(item, units) {
  if (!item) return []
  const base = unitLabel(units, item.baseUnit)
  return [
    { value: item.baseUnit, label: base, hint: '庫存基準單位' },
    ...item.unitConversions
      .filter((c) => !c.baseUnit)
      .map((c) => ({
        value: c.unit,
        label: unitLabel(units, c.unit),
        hint: `1 ${unitLabel(units, c.unit)}＝${formatFactor(c.factor)} ${base}`,
      })),
  ]
}

// 價格歷史的「備註」：撤銷原因，或駁回後的提醒
export function priceNote(price) {
  if (price.status === 'REVOKED') return `撤銷原因：${price.revokeReason ?? '—'}`
  if (price.status === 'REJECTED') return '已駁回，請重新新增價格'
  return ''
}

/**
 * 客戶料號在目前狀態下、目前使用者能做哪些操作（MDM-03）。清單的「⋯」選單和詳情頁共用。
 * 依後端規則：草稿與退回可修改、可送審；啟用後三個欄位都鎖定，只能停用；停用中可重新啟用。
 * 價格：客戶料號啟用中才能新增；撤銷只限業務主管。
 */
export function customerItemMappingActions(mapping, authStore) {
  if (!mapping) return {}
  const status = mapping.status
  const can = (permission) => authStore.hasPermission(permission)
  return {
    edit: ['DRAFT', 'RETURNED'].includes(status) && can('CUSTOMER_ITEM_MAPPING_UPDATE'),
    submit: ['DRAFT', 'RETURNED'].includes(status) && can('CUSTOMER_ITEM_MAPPING_SUBMIT'),
    deactivate: status === 'ACTIVE' && can('CUSTOMER_ITEM_MAPPING_STATUS_MANAGE'),
    activate: status === 'INACTIVE' && can('CUSTOMER_ITEM_MAPPING_STATUS_MANAGE'),
    createPrice: can('CUSTOMER_PRICE_CREATE'),
    revokePrice: can('CUSTOMER_PRICE_REVOKE'),
  }
}

// 清單「⋯」選單的項目
export function customerItemMappingMenuItems(mapping, authStore) {
  const actions = customerItemMappingActions(mapping, authStore)
  return [
    actions.edit && { key: 'edit', label: '編輯', icon: 'edit' },
    actions.submit && {
      key: 'submit',
      label: mapping.status === 'RETURNED' ? '重新送審' : '送審',
      icon: 'send',
    },
    actions.activate && { key: 'activate', label: '重新啟用', icon: 'play' },
    actions.deactivate && { key: 'deactivate', label: '停用', icon: 'pause', danger: true },
  ].filter(Boolean)
}
