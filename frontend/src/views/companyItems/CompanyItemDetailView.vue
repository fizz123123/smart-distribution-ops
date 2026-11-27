<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  activateCompanyItem,
  deactivateCompanyItem,
  fetchCompanyItem,
  submitCompanyItem,
  updateInventoryPolicy,
} from '@/api/companyItems'
import { fetchInventoryBalances } from '@/api/inventory'
import { fetchStandardPrices, revokeStandardPrice } from '@/api/standardPrices'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import RecordInfo from '@/components/RecordInfo.vue'
import StatusTag from '@/components/StatusTag.vue'
import ApprovalHistorySection from '@/components/approvals/ApprovalHistorySection.vue'
import ApprovalReturnNotice from '@/components/approvals/ApprovalReturnNotice.vue'
import ApprovalReviewCard from '@/components/approvals/ApprovalReviewCard.vue'
import CompanyItemFormDialog from '@/components/companyItems/CompanyItemFormDialog.vue'
import CompanyItemMappingsSection from '@/components/companyItems/CompanyItemMappingsSection.vue'
import CompanyItemReasonDialogs from '@/components/companyItems/CompanyItemReasonDialogs.vue'
import CompanyItemStandardPricesSection from '@/components/companyItems/CompanyItemStandardPricesSection.vue'
import NewStandardPriceDialog from '@/components/companyItems/NewStandardPriceDialog.vue'
import { useAsync } from '@/composables/useAsync'
import {
  companyItemActions,
  formatFactor,
  preferredSupplierText,
  requestedPeriodText,
  standardPriceText,
  unitLabel,
} from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 商品詳情（MDM-02）：上方卡片分基本資料、庫存、單位換算三區；下方是標準售價、客戶料號對應。
// 依「狀態＋權限」決定可用操作，規則和清單的「⋯」選單共用 companyItemActions。
// 目前庫存用料號查庫存餘額（GET /inventory/balances?keyword=），數字都是後端算好的；沒有庫存查看權限就不顯示。
const route = useRoute()
const authStore = useAuthStore()
const itemId = computed(() => Number(route.params.id))

const { data: item, isLoading, error, reload } = useAsync(() => fetchCompanyItem(itemId.value))
const historySection = ref(null)
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => companyItemActions(item.value, authStore))
const canViewMappings = computed(() => authStore.hasPermission('CUSTOMER_ITEM_MAPPING_VIEW'))

const formDialog = ref(null)

const baseUnitText = computed(() => unitLabel(units.value, item.value?.baseUnit))

// 後端沒有單一商品的庫存 API：用料號搜尋庫存清單，再找同一個商品
const canViewStock = authStore.hasPermission('INVENTORY_VIEW')
const { data: balancePage, reload: reloadBalance } = useAsync(
  () => fetchInventoryBalances({ keyword: item.value.itemCode, page: 0, size: 20 }),
  { immediate: false },
)
watch(
  () => item.value?.itemCode,
  (code) => code && canViewStock && reloadBalance(),
)
const balance = computed(
  () => balancePage.value?.content.find((b) => b.companyItemId === itemId.value) ?? null,
)
// 標準售價：所有版本，依狀態排序（後端排序，生效中在前）；沒有查看權限就不顯示
const canViewStandardPrice = authStore.hasPermission('STANDARD_PRICE_VIEW')
const {
  data: pricePage,
  isLoading: isPriceLoading,
  error: priceError,
  reload: reloadPrices,
} = useAsync(
  () =>
    fetchStandardPrices({ companyItemId: itemId.value, page: 0, size: 100, sort: 'status,asc' }),
  { immediate: canViewStandardPrice },
)
const pendingPrices = computed(() =>
  (pricePage.value?.content ?? []).filter((p) => p.status === 'PENDING_REVIEW'),
)
// 有新增權限但商品還沒啟用時，說明為什麼沒有按鈕（後端 STANDARD_PRICE_ITEM_INACTIVE）
const priceAddHint = computed(() =>
  !actions.value.addStandardPrice && authStore.hasPermission('STANDARD_PRICE_CREATE')
    ? '商品啟用後才能新增價格'
    : '',
)

// 查不到庫存紀錄時顯示「—」，不顯示 0
const stockText = (qty) => (balance.value ? `${formatFactor(qty)} ${baseUnitText.value}` : '—')
const conversions = computed(() => (item.value?.unitConversions ?? []).filter((c) => !c.baseUnit))

const statusNotice = computed(() => {
  switch (item.value?.status) {
    case 'DRAFT':
      return '這是草稿，資料確認後請送審。'
    case 'PENDING_APPROVAL':
      return '等待採購主管核准。核准前不能修改，核准後才能在訂單與採購單中使用。'
    case 'INACTIVE':
      return '已停用：新的訂單與採購單不能選用這項商品，舊單據與歷史資料都保留。'
    default:
      return ''
  }
})

// 對話框與命令
const openDialog = ref('') // deactivate、activate、safetyStock、revokePrice
const revoking = shallowRef(null) // 要撤銷的那筆標準售價
const safetyStockQty = ref(0)
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(name, price = null) {
  commandError.value = null
  revoking.value = price
  if (name === 'safetyStock') {
    safetyStockQty.value = Number(item.value.inventoryPolicy?.safetyStockBaseQty ?? 0)
  }
  openDialog.value = name
}

// update：把後端回傳的資料放回畫面（安全庫存回傳的是政策，不是整個商品；撤銷回傳的是價格，改成重新載入價格）
async function run(command, message, update = (updated) => (item.value = updated)) {
  isSubmitting.value = true
  commandError.value = null
  try {
    update(await command())
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => item.value.version

async function handleSubmit() {
  await run(
    () => submitCompanyItem(itemId.value, { version: version() }),
    `${item.value.itemCode} 已送審，等待採購主管核准`,
  )
  if (commandError.value) notify.error(commandError.value.message)
  else historySection.value?.reload()
}

// 核准或退回後：重新載入資料與核准紀錄
function handleDecided() {
  reload()
  historySection.value?.reload()
}

function handleConfirm(name, reason) {
  if (name === 'deactivate') {
    run(() => deactivateCompanyItem(itemId.value, { reason, version: version() }), '商品已停用')
  } else if (name === 'activate') {
    run(() => activateCompanyItem(itemId.value, { reason, version: version() }), '商品已重新啟用')
  } else if (name === 'safetyStock') {
    run(
      () =>
        updateInventoryPolicy(itemId.value, {
          safetyStockBaseQty: safetyStockQty.value,
          reason,
          // 安全庫存政策有自己的版本，和商品的版本分開
          version: item.value.inventoryPolicy?.version ?? 0,
        }),
      '安全庫存已更新',
      (policy) => (item.value = { ...item.value, inventoryPolicy: policy }),
    )
  } else if (name === 'revokePrice') {
    const p = revoking.value
    run(
      () => revokeStandardPrice(p.id, { reason, version: p.version }),
      '標準售價已撤銷',
      () => reloadPrices(),
    )
  }
}

function handleSaved(saved, { conversionFailure } = {}) {
  item.value = saved
  if (conversionFailure) {
    notify.error(`基本資料已更新，但單位換算沒有存成功：${conversionFailure.message}`)
  } else {
    notify.success('商品資料已更新')
  }
}

// 標準售價：新增後直接送覆核，重新載入讓新的一列和待覆核卡片出現
const priceDialog = ref(null)
function handlePriceSaved() {
  notify.success('標準售價已送業務主管覆核')
  reloadPrices()
}

// 一個［編輯］：依狀態與權限決定視窗裡哪些欄位能改
function openEdit() {
  formDialog.value.openEdit(item.value, {
    basic: actions.value.edit,
    conversions: actions.value.editConversions,
    supplier: actions.value.editSupplier,
  })
}
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="item">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'companyItems' }">商品清單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ item.itemCode }}</span>
        </nav>
        <h1>
          {{ item.name }}
          <span class="mono code">{{ item.itemCode }}</span>
          <StatusTag map="master" :code="item.status" />
        </h1>
        <!-- 狀態提示用一行彩色字，不用底色框；退回時附上核准紀錄裡最新的退回原因 -->
        <ApprovalReturnNotice
          v-if="item.status === 'RETURNED'"
          target-type="COMPANY_ITEM"
          :target-id="item.id"
        />
        <!-- 主管看得到下面的待核准卡片，就不再顯示「等待核准」提示 -->
        <p v-else-if="statusNotice && !actions.review" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
      </header>

      <!-- 待核准：商品本身，以及待覆核的標準售價（一筆一張卡片） -->
      <ApprovalReviewCard
        v-if="actions.review"
        target-type="COMPANY_ITEM"
        :target-id="item.id"
        :target-label="item.name"
        @decided="handleDecided"
      />
      <template v-if="actions.reviewStandardPrice">
        <ApprovalReviewCard
          v-for="p in pendingPrices"
          :key="p.id"
          target-type="STANDARD_PRICE"
          :target-id="p.id"
          :target-label="`${item.itemCode} 標準售價 ${standardPriceText(p, units)}`"
          @decided="reloadPrices"
        >
          {{ standardPriceText(p, units)
          }}<span class="subject-note">{{ requestedPeriodText(p) }}</span>
        </ApprovalReviewCard>
      </template>

      <section class="card info" aria-label="商品資料">
        <div class="info-head">
          <div class="actions">
            <button
              v-if="actions.deactivate"
              type="button"
              class="btn-quiet"
              @click="open('deactivate')"
            >
              <AppIcon name="pause" :size="15" />停用
            </button>
            <button v-if="actions.activate" type="button" class="btn" @click="open('activate')">
              <span class="lead"><AppIcon name="play" :size="15" />重新啟用</span>
            </button>
            <button
              v-if="actions.edit || actions.editConversions"
              type="button"
              class="btn"
              @click="openEdit"
            >
              <span class="lead"><AppIcon name="edit" :size="15" />編輯</span>
            </button>
            <button
              v-if="actions.submit"
              type="button"
              class="btn btn-primary"
              :disabled="isSubmitting"
              @click="handleSubmit"
            >
              <span class="lead">
                <AppIcon name="send" :size="15" />{{
                  item.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <!-- 基本資料、庫存、單位換算三區並排，中間用灰線隔開；窄螢幕改上下排 -->
        <div class="groups">
          <section class="group" aria-labelledby="basic-title">
            <h3 id="basic-title" class="group-title">基本資料</h3>
            <dl class="pairs">
              <div>
                <dt>公司料號</dt>
                <dd class="mono">{{ item.itemCode }}</dd>
              </div>
              <div>
                <dt>品名</dt>
                <dd>{{ item.name }}</dd>
              </div>
              <div>
                <dt>庫存基準單位</dt>
                <dd>{{ baseUnitText }}</dd>
              </div>
              <div>
                <dt>偏好供應商</dt>
                <dd>{{ preferredSupplierText(item) }}</dd>
              </div>
            </dl>
          </section>
          <section class="group" aria-labelledby="stock-title">
            <h3 id="stock-title" class="group-title">庫存</h3>
            <dl class="pairs">
              <div>
                <dt>安全庫存</dt>
                <dd class="nums">
                  {{ formatFactor(item.inventoryPolicy?.safetyStockBaseQty ?? 0) }}
                  {{ baseUnitText }}
                  <button
                    v-if="actions.safetyStock"
                    type="button"
                    class="link-btn"
                    @click="open('safetyStock')"
                  >
                    修改<span class="sr-only">安全庫存</span>
                  </button>
                </dd>
              </div>
              <!-- 現有、已預留、可用：後端庫存餘額的 onHandQty、reservedQty、availableQty -->
              <template v-if="canViewStock">
                <div>
                  <dt>現有</dt>
                  <dd class="nums">{{ stockText(balance?.onHandQty) }}</dd>
                </div>
                <div>
                  <dt>已預留</dt>
                  <dd class="nums">{{ stockText(balance?.reservedQty) }}</dd>
                </div>
                <div>
                  <dt>可用</dt>
                  <dd class="nums">{{ stockText(balance?.availableQty) }}</dd>
                </div>
              </template>
            </dl>
          </section>
          <!-- 單位換算：除了基準單位以外還能用哪些單位交易；修改走上方的「編輯」 -->
          <section class="group" aria-labelledby="conversions-title">
            <h3 id="conversions-title" class="group-title">
              單位換算<span class="group-count mono">{{ conversions.length }}</span>
            </h3>
            <table v-if="conversions.length" class="conv-table">
              <caption class="sr-only">
                這項商品可以交易的單位與換算
              </caption>
              <thead>
                <tr>
                  <th scope="col">單位</th>
                  <th scope="col">換算成{{ baseUnitText }}</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="c in conversions" :key="c.unit">
                  <td>{{ unitLabel(units, c.unit) }}</td>
                  <td class="nums">
                    1 {{ unitLabel(units, c.unit) }} ＝ {{ formatFactor(c.factor) }}
                    {{ baseUnitText }}
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted conv-empty">只用基準單位（{{ baseUnitText }}）交易</p>
          </section>
        </div>

        <dl class="record-line">
          <RecordInfo :created-at="item.createdAt" :updated-at="item.updatedAt" />
        </dl>
      </section>

      <CompanyItemStandardPricesSection
        v-if="canViewStandardPrice"
        :page="pricePage"
        :is-loading="isPriceLoading"
        :error="priceError"
        :units="units ?? []"
        :can-add="actions.addStandardPrice"
        :add-hint="priceAddHint"
        :can-revoke="actions.revokeStandardPrice"
        @add="priceDialog.openCreate()"
        @revoke="open('revokePrice', $event)"
        @reload="reloadPrices"
      />

      <CompanyItemMappingsSection
        v-if="canViewMappings"
        :item-id="item.id"
        :item-code="item.itemCode"
      />

      <ApprovalHistorySection
        ref="historySection"
        target-type="COMPANY_ITEM"
        :target-id="item.id"
        :created-at="item.createdAt"
      />
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
  </div>

  <CompanyItemFormDialog ref="formDialog" :units="units ?? []" @saved="handleSaved" />

  <NewStandardPriceDialog
    ref="priceDialog"
    :item="item"
    :units="units ?? []"
    @saved="handlePriceSaved"
  />

  <CompanyItemReasonDialogs
    v-model:open-dialog="openDialog"
    :units="units ?? []"
    v-model:safety-stock-qty="safetyStockQty"
    :item="item"
    :price-label="revoking ? standardPriceText(revoking, units ?? []) : ''"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="handleConfirm"
  />
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding-top: 2px;
}

.page-head {
  min-height: var(--bar-h);
  padding: 2px var(--tools-w) 0 4px;
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--ink-3);
}

.crumb a {
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.crumb a:hover {
  text-decoration: underline;
}

.page-head h1 {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  margin-top: 4px;
  font-size: 24px;
  font-weight: 800;
  color: var(--accent-strong);
}

.page-head h1 .code {
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--accent);
}

.notice .icon {
  flex: none;
}

.info {
  padding: 20px 24px 22px;
}

.info-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 12px 20px;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}

.actions .btn {
  min-width: 0;
  justify-content: center;
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

/* 三區並排、欄位名在左；區塊之間一條灰線 */
.groups {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  margin-top: 18px;
}

.group:not(:last-child) {
  padding-right: 28px;
}

.group + .group {
  padding-left: 28px;
  border-left: 1px solid var(--line);
}

.group-title {
  margin-bottom: 12px;
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.group-count {
  margin-left: 8px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink-3);
}

/* 單位換算的小表格：字級同左邊兩區 */
.conv-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 14px;
}

.conv-table th {
  padding: 0 8px 6px 0;
  border-bottom: 1px solid var(--line);
  font-size: 12px;
  font-weight: 400;
  text-align: left;
  color: var(--ink-3);
}

.conv-table td {
  padding: 7px 8px 7px 0;
  border-bottom: 1px solid var(--line);
  color: var(--ink);
}

.conv-table tr:last-child td {
  border-bottom: 0;
}

.conv-empty {
  font-size: 13.5px;
}

.pairs {
  display: grid;
  gap: 10px;
  margin: 0;
}

.pairs > div {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  align-items: baseline;
  gap: 12px;
}

.pairs dt {
  font-size: 12px;
  color: var(--ink-3);
}

.pairs dd {
  margin: 0;
  font-size: 14px;
  font-weight: 400;
  color: var(--ink);
  overflow-wrap: anywhere;
}

/* 數量用等寬數字對齊 */
.nums {
  font-variant-numeric: tabular-nums;
}

.muted {
  color: var(--ink-3);
}

.subject-note {
  margin-left: 12px;
  font-size: 13px;
  font-weight: 400;
  color: var(--ink-3);
}

.record-line {
  margin: 12px 0 0;
}

.link-btn {
  margin-left: 8px;
  padding: 0;
  border: 0;
  background: none;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--accent);
  cursor: pointer;
}

.link-btn:hover {
  text-decoration: underline;
}

.state {
  padding: 40px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

@media (max-width: 960px) {
  .groups {
    grid-template-columns: minmax(0, 1fr);
  }

  .group:not(:last-child) {
    padding-right: 0;
    padding-bottom: 16px;
  }

  .group + .group {
    padding-top: 16px;
    padding-left: 0;
    border-top: 1px solid var(--line);
    border-left: 0;
  }
}
</style>
