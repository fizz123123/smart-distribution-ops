// 客戶料號與價格的顯示設定：清單設定、價格欄位、可用操作。
import { formatFactor, unitLabel } from '@/config/companyItems'
import { isEffectivePrice } from '@/utils/customerPriceDisplay'
import { formatMoney } from '@/utils/format'

// 價格文字，例如「捲 118.00」
export const priceText = (price, units) =>
  `${unitLabel(units, price.pricingUnit)} ${formatMoney(price.unitPriceExcludingTax)}`

// 可以撤銷的價格版本（客戶價格、標準售價共用）：核准過、沒有撤銷的版本，
// 包含被後面版本接手的舊版本（REPLACED），同後端 PriceStatus.APPROVED_VERSIONS
export const isRevocablePrice = (price) => ['ACTIVE', 'REPLACED'].includes(price.status)

/**
 * 清單「價格審核」欄：依這筆客戶料號的價格版本算出（代碼見 status.js 的 price）。
 * 後端取價順序：先找有效的客戶價格，沒有就用公司料號的標準售價，兩種都沒有訂單才不能送審。
 * 所以沒有客戶價格時，再看有沒有標準售價：有就灰字「用標準售價」，沒有才紅字提醒。
 * 「有效」只看後端的狀態與效期狀態（effectiveState），不和今天比日期。
 * @param standardPrices 這個公司料號生效中的標準售價；null 代表沒有查看權限、不知道
 */
export function priceReviewOf(mapping, prices, standardPrices = null) {
  if (mapping.status !== 'ACTIVE') return 'INACTIVE_MAPPING'
  const hasActive = prices.some(isEffectivePrice)
  const hasPending = prices.some((p) => p.status === 'PENDING_REVIEW')
  if (hasActive) return hasPending ? 'ACTIVE_WITH_PENDING' : 'ACTIVE'
  if (hasPending) return 'PENDING_REVIEW'
  if (standardPrices === null) return 'NO_CUSTOMER_PRICE'
  return standardPrices.some(isEffectivePrice) ? 'STANDARD' : 'NONE'
}

// 清單用的顯示列：一個計價單位一列，還沒有價格時也佔一列（搜尋只比對字串欄位，所以把客戶與公司料號攤平）
export const toMappingRows = (mapping, prices, units, standardPrices = null) => {
  const base = {
    ...mapping,
    customerName: mapping.customer.name,
    customerCode: mapping.customer.customerCode,
    itemCode: mapping.companyItem.itemCode,
    itemName: mapping.companyItem.name,
  }
  const own = prices.filter((p) => p.customerItemMappingId === mapping.id)
  // 同一個公司料號的標準售價；有計價單位時只看同單位
  const standardOf = (unit) =>
    standardPrices &&
    standardPrices.filter(
      (p) => p.companyItemId === mapping.companyItem.id && (!unit || p.pricingUnit === unit),
    )
  const unitCodes = [...new Set(own.map((p) => p.pricingUnit))]
  if (!unitCodes.length) {
    return [
      {
        ...base,
        unit: '—',
        unitPrice: null,
        priceReview: priceReviewOf(mapping, own, standardOf(null)),
      },
    ]
  }
  return unitCodes.map((pricingUnit) => {
    const sameUnit = own.filter((p) => p.pricingUnit === pricingUnit)
    return {
      ...base,
      pricingUnit,
      unit: unitLabel(units, pricingUnit),
      unitPrice: sameUnit.find(isEffectivePrice)?.unitPriceExcludingTax ?? null,
      // 還沒有生效價格、只有待覆核的新單位：清單顯示送審中的金額，旁邊的「待覆核」說明它還沒生效
      pendingPrice:
        sameUnit.find((p) => p.status === 'PENDING_REVIEW')?.unitPriceExcludingTax ?? null,
      priceReview: priceReviewOf(mapping, sameUnit, standardOf(pricingUnit)),
    }
  })
}

export const customerItemMappingsList = {
  title: '客戶料號與價格',
  searchPlaceholder: '客戶料號、公司料號或品名',
  primaryAction: '新增客戶料號',
  statusMap: 'master',
  paged: true, // 分頁、搜尋、狀態交給後端（一個分頁籤一個狀態）
  // 新版面（ListPage 的 config.modern）：底線分頁籤、卡片撐滿畫面高度；操作直接排成圖示
  modern: true,
  directActions: true,
  keepPaginationVisible: true,
  paginationUnit: '個客戶料號', // 一個客戶料號可能拆成多列（一個單位一列），總數算的是客戶料號
  // 點欄位標題排序，由後端排；「客戶」欄依客戶編號排。沒點時用後端預設（客戶編號、客戶料號）
  sortPlacement: 'header',
  sortFields: [
    { key: 'customerItemCode', label: '客戶料號' },
    { key: 'itemCode', label: '公司料號' },
    { key: 'customerName', label: '客戶', apiKey: 'customerCode' },
  ],
  tabs: [
    { label: '全部' },
    { label: '啟用', status: 'ACTIVE', groupStart: true },
    { label: '停用', status: 'INACTIVE' },
    { label: '草稿', status: 'DRAFT', groupStart: true },
    { label: '待核准', status: 'PENDING_APPROVAL' },
    { label: '已退回', status: 'RETURNED' },
  ],
  columns: [
    { key: 'customerItemCode', label: '客戶料號', type: 'doc', width: '160px' },
    // 品名和客戶依比例分配；料號、單位、單價與兩個狀態固定寬度，狀態欄不佔多餘空間
    { key: 'itemCode', label: '公司料號・品名', type: 'text', sub: 'itemName', width: '30%' },
    { key: 'customerName', label: '客戶', type: 'text', sub: 'customerCode' },
    { key: 'unit', label: '單位', type: 'text', align: 'right', width: '80px' },
    { key: 'unitPrice', label: '未稅單價', type: 'money', width: '130px' },
    { key: 'priceReview', label: '價格審核', type: 'status', map: 'price', width: '130px' },
    { key: 'status', label: '狀態', type: 'status', width: '110px' },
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
 * 客戶料號在目前狀態下、目前使用者能做哪些操作（MDM-03）。清單每一列的操作按鈕和詳情頁共用。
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
    // 待核准時業務主管在詳情頁直接核准；待覆核的價格也在這頁覆核（不能核准自己的，後端會擋）
    review: status === 'PENDING_APPROVAL' && can('CUSTOMER_ITEM_MAPPING_APPROVE'),
    reviewPrice: can('CUSTOMER_PRICE_APPROVE'),
  }
}

// 清單每一列的操作按鈕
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
