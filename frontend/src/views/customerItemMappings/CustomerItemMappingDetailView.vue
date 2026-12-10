<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { fetchCompanyItem, fetchCompanyItems } from '@/api/companyItems'
import {
  activateCustomerItemMapping,
  deactivateCustomerItemMapping,
  fetchCustomerItemMapping,
  submitCustomerItemMapping,
} from '@/api/customerItemMappings'
import { revokeCustomerPrice } from '@/api/customerPrices'
import { fetchCustomers } from '@/api/customers'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import RecordInfo from '@/components/RecordInfo.vue'
import StatusTag from '@/components/StatusTag.vue'
import ApprovalHistorySection from '@/components/approvals/ApprovalHistorySection.vue'
import ApprovalReturnNotice from '@/components/approvals/ApprovalReturnNotice.vue'
import ApprovalReviewCard from '@/components/approvals/ApprovalReviewCard.vue'
import CustomerItemMappingFormDialog from '@/components/customerItemMappings/CustomerItemMappingFormDialog.vue'
import CustomerItemMappingReasonDialogs from '@/components/customerItemMappings/CustomerItemMappingReasonDialogs.vue'
import CustomerPriceHistory from '@/components/customerItemMappings/CustomerPriceHistory.vue'
import NewPriceDialog from '@/components/customerItemMappings/NewPriceDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { useCustomerPricePage } from '@/composables/useCustomerPricePage'
import { requestedPeriodText, standardPriceText, unitLabel } from '@/config/companyItems'
import {
  customerItemMappingActions,
  isRevocablePrice,
  priceText,
} from '@/config/customerItemMappings'
import { useAuthStore } from '@/stores/auth'
import { priceDisplayState } from '@/utils/customerPriceDisplay'
import { formatDate, formatMoney } from '@/utils/format'
import { notify } from '@/utils/notify'

// 客戶料號詳情（MDM-03）：基本資料與操作按鈕，下面依序是「價格｜核准紀錄」左右並排、價格歷程。
// 依「狀態＋權限」決定可用操作，規則和清單每一列的操作按鈕共用 customerItemMappingActions。
// 價格掛在客戶料號底下：客戶料號啟用中才能新增；新增後直接送覆核，不能修改，只能撤銷或再新增。
// 價格用分頁籤分成生效價格、待生效、待覆核，生效與否由後端的 effectiveState 判斷；每個分頁籤各查各的、一次一頁。
const route = useRoute()
const authStore = useAuthStore()
const mappingId = computed(() => Number(route.params.id))

const {
  data: mapping,
  isLoading,
  error,
  reload,
} = useAsync(() => fetchCustomerItemMapping(mappingId.value))
const historySection = ref(null)
const { data: units } = useAsync(fetchUnits)

// 價格：三個分頁籤各一個查詢，下面的價格歷程是不分狀態的全部版本
// 沒有客戶價格查看權限（CUSTOMER_PRICE_VIEW）時不查，價格看板與價格歷程都不顯示，同其他沒權限的區塊
const canViewPrices = authStore.hasPermission('CUSTOMER_PRICE_VIEW')
const priceOptions = { immediate: canViewPrices }
const effectiveQuery = useCustomerPricePage(
  mappingId,
  { effectiveState: 'EFFECTIVE' },
  priceOptions,
)
const upcomingQuery = useCustomerPricePage(mappingId, { effectiveState: 'UPCOMING' }, priceOptions)
const pendingQuery = useCustomerPricePage(mappingId, { status: 'PENDING_REVIEW' }, priceOptions)
const historyQuery = useCustomerPricePage(mappingId, {}, priceOptions)
const PRICE_TABS = [
  { name: 'effective', label: '生效價格', query: effectiveQuery, empty: '目前沒有生效的客戶價格' },
  { name: 'upcoming', label: '待生效', query: upcomingQuery, empty: '目前沒有待生效的價格' },
  { name: 'pending', label: '待覆核', query: pendingQuery, empty: '目前沒有待覆核的價格' },
]
const priceTab = ref('effective')
const boardTab = computed(() => PRICE_TABS.find((t) => t.name === priceTab.value))
const boardQuery = computed(() => boardTab.value.query)
const pricePage = computed(() => boardQuery.value.data.value)
const isPriceLoading = computed(() => boardQuery.value.isLoading.value)
const priceError = computed(() => boardQuery.value.error.value)
const boardPrices = computed(() => boardQuery.value.rows.value)
const pendingPrices = pendingQuery.rows
const historyPrices = historyQuery.rows
const historyPage = historyQuery.data
const historyLoading = historyQuery.isLoading
const historyError = historyQuery.error
const historyCurrentPage = historyQuery.currentPage

function reloadPrices() {
  if (!canViewPrices) return Promise.resolve()
  return Promise.all([
    effectiveQuery.reload(),
    upcomingQuery.reload(),
    pendingQuery.reload(),
    historyQuery.reload(),
  ])
}

// 公司料號詳情：新增價格時要用它的單位換算決定可選的計價單位
const { data: companyItem, reload: loadCompanyItem } = useAsync(
  () => fetchCompanyItem(mapping.value.companyItem.id),
  { immediate: false },
)
watch(
  () => mapping.value?.companyItem.id,
  (id) => id && loadCompanyItem(),
)

// 編輯對話框的選項（已啟用的客戶與公司料號），按［編輯］時才取
const { data: customerPage, reload: loadCustomers } = useAsync(
  () => fetchCustomers({ status: 'ACTIVE', page: 0, size: 100 }),
  { immediate: false },
)
const { data: itemPage, reload: loadItems } = useAsync(
  () => fetchCompanyItems({ status: 'ACTIVE', page: 0, size: 100 }),
  { immediate: false },
)

const actions = computed(() => customerItemMappingActions(mapping.value, authStore))

// 右邊的核准紀錄：看客戶料號本身的，或某一筆價格的
const approvalKind = ref('mapping') // mapping 料號、price 價格
const selectedPriceId = ref(null)
const selectedRecord = shallowRef(null)
// 下拉選單只列畫面上已經載入的價格；正在看的那一筆要留著，不因為另一區翻頁就不見
const prices = computed(() => {
  const records = [
    ...effectiveQuery.rows.value,
    ...upcomingQuery.rows.value,
    ...pendingQuery.rows.value,
    ...historyPrices.value,
  ]
  if (selectedRecord.value && !records.some((p) => p.id === selectedRecord.value.id)) {
    records.push(selectedRecord.value)
  }
  return [...new Map(records.map((p) => [p.id, p])).values()]
})
const selectedPrice = computed(() => prices.value.find((p) => p.id === selectedPriceId.value))
watch(selectedPrice, (price) => {
  if (price) selectedRecord.value = price
})
watch(prices, (list) => {
  if (!list.some((p) => p.id === selectedPriceId.value)) selectedPriceId.value = list[0]?.id ?? null
})

// 從價格表或價格歷程點某一筆價格：右邊切到這筆價格的核准紀錄
function selectPrice(price) {
  selectedRecord.value = price
  selectedPriceId.value = price.id
  approvalKind.value = 'price'
}

// 價格覆核或撤銷後：價格重新查，右邊正在看價格的核准紀錄時也更新
function priceDecided() {
  reloadPrices()
  if (approvalKind.value === 'price') historySection.value?.reload()
}

const formDialog = ref(null)
const priceDialog = ref(null)

const statusNotice = computed(() => {
  switch (mapping.value?.status) {
    case 'DRAFT':
      return '此為草稿，確認資料後請送審。'
    case 'PENDING_APPROVAL':
      return '等待業務主管核准。核准前無法修改，核准後即可設定價格。'
    case 'ACTIVE':
      return '已啟用的客戶料號無法修改；如需更正，請停用後重新建立。'
    case 'INACTIVE':
      return '已停用：新訂單無法選用此客戶料號，既有訂單與價格歷史均保留。'
    default:
      return ''
  }
})

function openEdit() {
  loadCustomers()
  loadItems()
  formDialog.value.openEdit(mapping.value)
}

// 對話框與命令
const openDialog = ref('') // deactivate、activate、revoke
const revoking = shallowRef(null) // 要撤銷的那筆價格
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(name, price = null) {
  commandError.value = null
  revoking.value = price
  openDialog.value = name
}

// update：把後端回傳的資料放回畫面（撤銷回傳的是價格，改成重新載入價格）
async function run(command, message, update = (updated) => (mapping.value = updated)) {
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

const version = () => mapping.value.version

async function handleSubmit() {
  await run(
    () => submitCustomerItemMapping(mappingId.value, { version: version() }),
    `${mapping.value.customerItemCode} 已送審，等待業務主管核准`,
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
    run(
      () => deactivateCustomerItemMapping(mappingId.value, { reason, version: version() }),
      '客戶料號已停用',
    )
  } else if (name === 'activate') {
    run(
      () => activateCustomerItemMapping(mappingId.value, { reason, version: version() }),
      '客戶料號已重新啟用',
    )
  } else if (name === 'revoke') {
    const p = revoking.value
    run(
      () => revokeCustomerPrice(p.id, { reason, version: p.version }),
      '價格已撤銷',
      () => priceDecided(),
    )
  }
}

function handleSaved(saved) {
  mapping.value = saved
  notify.success('客戶料號已更新')
}

function handlePriceSaved(price) {
  notify.success(`已新增「${priceText(price, units.value)}」，等待業務主管覆核`)
  reloadPrices()
}
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="mapping">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'customerItemMappings' }">客戶料號與價格</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ mapping.customerItemCode }}</span>
        </nav>
        <h1>
          {{ mapping.customer.name }}
          <span class="mono code">{{ mapping.customerItemCode }}</span>
          <StatusTag map="master" :code="mapping.status" />
        </h1>
        <!-- 狀態提示用一行彩色字，不用底色框；退回時附上核准紀錄裡最新的退回原因 -->
        <ApprovalReturnNotice
          v-if="mapping.status === 'RETURNED'"
          target-type="CUSTOMER_ITEM_MAPPING"
          :target-id="mapping.id"
        />
        <!-- 主管看得到下面的待核准卡片，就不再顯示「等待核准」提示 -->
        <p v-else-if="statusNotice && !actions.review" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
      </header>

      <!-- 待核准：客戶料號本身，以及待覆核的價格（一筆一張卡片） -->
      <ApprovalReviewCard
        v-if="actions.review"
        target-type="CUSTOMER_ITEM_MAPPING"
        :target-id="mapping.id"
        :target-label="mapping.customerItemCode"
        @decided="handleDecided"
      />
      <template v-if="actions.reviewPrice">
        <ApprovalReviewCard
          v-for="p in pendingPrices"
          :key="p.id"
          target-type="CUSTOMER_PRICE"
          :target-id="p.id"
          :target-label="`${mapping.customerItemCode} ${priceText(p, units)}`"
          @decided="priceDecided"
        >
          {{ standardPriceText(p, units)
          }}<span class="subject-note">{{ requestedPeriodText(p) }}</span>
        </ApprovalReviewCard>
      </template>

      <section class="card info" aria-label="客戶料號資料">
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
            <button v-if="actions.edit" type="button" class="btn" @click="openEdit">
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
                  mapping.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <!-- 排法同客戶詳情：客戶、對應商品左右並排，窄螢幕改上下排 -->
        <div class="groups">
          <section class="group" aria-labelledby="customer-title">
            <h3 id="customer-title" class="group-title">客戶</h3>
            <dl class="pairs">
              <div>
                <dt>客戶名稱</dt>
                <dd>{{ mapping.customer.name }}</dd>
              </div>
              <div>
                <dt>客戶編號</dt>
                <dd class="mono">{{ mapping.customer.customerCode }}</dd>
              </div>
              <div>
                <dt>客戶料號</dt>
                <dd class="mono">{{ mapping.customerItemCode }}</dd>
              </div>
            </dl>
          </section>
          <section class="group" aria-labelledby="item-title">
            <h3 id="item-title" class="group-title">對應商品</h3>
            <dl class="pairs">
              <div>
                <dt>品名</dt>
                <dd>{{ mapping.companyItem.name }}</dd>
              </div>
              <div>
                <dt>公司料號</dt>
                <dd class="mono">{{ mapping.companyItem.itemCode }}</dd>
              </div>
              <div>
                <dt>庫存基準單位</dt>
                <dd>{{ unitLabel(units, mapping.companyItem.baseUnit) }}</dd>
              </div>
            </dl>
          </section>
        </div>

        <dl class="record-line">
          <RecordInfo :created-at="mapping.createdAt" :updated-at="mapping.updatedAt" />
        </dl>
      </section>

      <!-- 左邊價格、右邊核准紀錄；窄螢幕改上下排 -->
      <section
        class="card price-approval"
        :class="{ 'no-prices': !canViewPrices }"
        :aria-label="canViewPrices ? '價格與核准紀錄' : '核准紀錄'"
      >
        <div v-if="canViewPrices" class="price-board">
          <div class="panel-heading">
            <h3 id="prices-title"><AppIcon name="tag" />價格<span class="unit-note">未稅</span></h3>
            <button
              v-if="actions.createPrice && mapping.status === 'ACTIVE'"
              type="button"
              class="btn btn-primary"
              :disabled="!companyItem"
              @click="priceDialog.openCreate()"
            >
              <span class="lead"><AppIcon name="plus" :size="15" />新增價格</span>
            </button>
            <span v-else-if="actions.createPrice" class="head-note"
              >客戶料號啟用後即可新增價格</span
            >
          </div>
          <el-tabs v-model="priceTab">
            <el-tab-pane v-for="t in PRICE_TABS" :key="t.name" :name="t.name">
              <template #label>
                {{ t.label
                }}<span v-if="t.query.data.value" class="tab-count">{{
                  t.query.data.value.totalElements
                }}</span>
              </template>
            </el-tab-pane>
          </el-tabs>

          <p v-if="priceError" class="state error" role="alert">
            {{ priceError.message }}
            <button type="button" class="btn" @click="boardQuery.reload()">重新載入</button>
          </p>
          <div v-else class="panel-scroll" :aria-busy="isPriceLoading">
            <table class="table" aria-labelledby="prices-title">
              <thead>
                <tr>
                  <th scope="col">計價單位</th>
                  <th scope="col" class="amount">未稅單價</th>
                  <th scope="col">生效日</th>
                  <th scope="col">截止日</th>
                  <th scope="col" class="action-cell"><span class="sr-only">操作</span></th>
                </tr>
              </thead>
              <tbody>
                <tr v-if="isPriceLoading && !pricePage">
                  <td colspan="5" class="state loading-hint">載入中…</td>
                </tr>
                <tr v-for="p in boardPrices" :key="p.id">
                  <td>{{ unitLabel(units, p.pricingUnit) }}</td>
                  <td class="amount mono">{{ formatMoney(p.unitPriceExcludingTax) }}</td>
                  <td class="mono">{{ p.effectiveFrom || '核准當日' }}</td>
                  <td class="mono">{{ p.effectiveTo || '不限期' }}</td>
                  <td class="action-cell">
                    <div class="price-actions">
                      <button
                        v-if="isRevocablePrice(p) && actions.revokePrice"
                        type="button"
                        class="btn-quiet sm"
                        :disabled="isSubmitting"
                        @click="open('revoke', p)"
                      >
                        撤銷<span class="sr-only">{{ priceText(p, units) }}</span>
                      </button>
                      <el-tooltip content="查看核准紀錄">
                        <button
                          type="button"
                          class="icon-btn"
                          :aria-label="`查看 ${priceText(p, units)} 的核准紀錄`"
                          @click="selectPrice(p)"
                        >
                          <AppIcon name="clock" :size="17" />
                        </button>
                      </el-tooltip>
                    </div>
                  </td>
                </tr>
                <tr v-if="pricePage && !boardPrices.length">
                  <td colspan="5" class="state">{{ boardTab.empty }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <el-pagination
            v-if="pricePage && !priceError"
            class="panel-pager"
            :current-page="boardQuery.currentPage.value"
            :page-size="pricePage.size"
            :total="pricePage.totalElements"
            layout="prev, pager, next"
            size="small"
            hide-on-single-page
            :disabled="isPriceLoading"
            @current-change="(page) => boardQuery.reload(page)"
          />
        </div>

        <div class="approval-panel">
          <div class="panel-heading">
            <h3><AppIcon name="clock" />核准紀錄</h3>
          </div>
          <!-- 看不到價格時只有料號的核准紀錄，不用分頁籤 -->
          <el-tabs v-if="canViewPrices" v-model="approvalKind">
            <el-tab-pane label="料號" name="mapping" />
            <el-tab-pane label="價格" name="price" />
          </el-tabs>
          <el-select
            v-if="approvalKind === 'price'"
            v-model="selectedPriceId"
            class="price-select"
            placeholder="選擇價格"
            aria-label="選擇要查看核准紀錄的價格"
          >
            <el-option
              v-for="p in prices"
              :key="p.id"
              :value="p.id"
              :label="`${priceText(p, units)}・${priceDisplayState(p).label}・${formatDate(p.createdAt)} 建立`"
            />
          </el-select>
          <div class="panel-scroll">
            <ApprovalHistorySection
              v-if="approvalKind === 'mapping' || selectedPrice"
              :key="`${approvalKind}-${selectedPriceId}`"
              ref="historySection"
              accordion
              :target-type="approvalKind === 'mapping' ? 'CUSTOMER_ITEM_MAPPING' : 'CUSTOMER_PRICE'"
              :target-id="approvalKind === 'mapping' ? mapping.id : selectedPrice.id"
              :created-at="approvalKind === 'mapping' ? mapping.createdAt : selectedPrice.createdAt"
            />
            <p v-else class="state">尚無價格可查看核准紀錄</p>
          </div>
        </div>
      </section>

      <template v-if="canViewPrices">
        <p v-if="historyError" class="card state error" role="alert">
          {{ historyError.message }}
          <button type="button" class="btn" @click="historyQuery.reload()">重新載入價格歷程</button>
        </p>
        <p v-else-if="historyLoading && !historyPage" class="card state loading-hint">
          價格歷程載入中…
        </p>
        <CustomerPriceHistory
          v-else
          :prices="historyPrices"
          :units="units ?? []"
          @select="selectPrice"
        >
          <template #pagination>
            <el-pagination
              v-if="historyPage"
              :current-page="historyCurrentPage"
              :page-size="historyPage.size"
              :total="historyPage.totalElements"
              :pager-count="5"
              layout="prev, pager, next"
              size="small"
              hide-on-single-page
              :disabled="historyLoading"
              @current-change="(page) => historyQuery.reload(page)"
            />
          </template>
        </CustomerPriceHistory>
      </template>
    </template>

    <p v-else-if="isLoading" class="card state page-placeholder">
      <span class="loading-hint">載入中…</span>
    </p>
  </div>

  <CustomerItemMappingFormDialog
    ref="formDialog"
    :customers="customerPage?.content ?? []"
    :items="itemPage?.content ?? []"
    @saved="handleSaved"
  />
  <NewPriceDialog
    ref="priceDialog"
    :mapping="mapping"
    :item="companyItem"
    :units="units ?? []"
    @saved="handlePriceSaved"
  />
  <CustomerItemMappingReasonDialogs
    v-model:open-dialog="openDialog"
    :mapping="mapping"
    :price-label="revoking ? priceText(revoking, units) : ''"
    :is-submitting="isSubmitting"
    :error="commandError"
    @confirm="handleConfirm"
  />
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
  padding-top: 2px;
}

.page-head {
  min-height: var(--bar-h);
  padding: 0 var(--tools-w) 0 4px;
}

/* 頁面位置：和右上角的重新整理、通知同一個高度（工具列高 --bar-h，圖示置中），字也放大到差不多 */
.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  box-sizing: border-box;
  min-height: 44px;
  padding-top: 12px;
  font-size: 15px;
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
  margin-top: 8px;
  font-size: 24px;
  font-weight: 800;
  color: var(--accent-strong);
}

.page-head h1 .code {
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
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

.actions .btn,
.panel-heading .btn {
  min-width: 0;
  justify-content: center;
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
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

/* 基本資料：同客戶詳情，兩組左右並排、欄位名在左 */
.groups {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  margin-top: 18px;
}

.group:first-child {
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

.pairs {
  display: grid;
  gap: 10px;
  margin: 0;
}

.pairs > div {
  display: grid;
  grid-template-columns: 88px minmax(0, 1fr);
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

.record-line {
  margin: 12px 0 0;
}

/* 價格｜核准紀錄：左右 3:2，中間一條分隔線 */
.price-approval {
  display: grid;
  grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
}

.price-board,
.approval-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 14px 20px 16px;
}

.approval-panel {
  border-left: 1px solid var(--line);
}

/* 看不到價格：只剩核准紀錄，撐滿整張卡片 */
.price-approval.no-prices {
  grid-template-columns: minmax(0, 1fr);
}

.no-prices .approval-panel {
  border-left: 0;
}

.panel-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 36px;
}

.panel-heading h3 {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 700;
  color: var(--ink);
}

.panel-heading h3 .icon {
  color: var(--accent);
}

.unit-note,
.head-note {
  font-size: 12.5px;
  font-weight: 400;
  color: var(--ink-3);
}

.price-approval :deep(.el-tabs__header) {
  margin-bottom: 8px;
}

/* 內容太多時各自捲動，左右兩邊不互相撐高 */
.panel-scroll {
  flex: 1;
  min-height: 0;
  max-height: 340px;
  overflow: auto;
}

.panel-scroll .table {
  min-width: 460px;
}

.table .amount {
  text-align: right;
}

.table td.amount {
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
}

.action-cell {
  width: 112px;
}

.price-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.btn-quiet.sm {
  padding: 4px 12px;
  border: 1px solid var(--line);
  font-size: 12.5px;
  color: var(--danger);
  white-space: nowrap;
}

.panel-pager {
  justify-content: flex-end;
  padding-top: 8px;
}

.subject-note {
  margin-left: 12px;
  font-size: 13px;
  font-weight: 400;
  color: var(--ink-3);
}

.price-select {
  width: 100%;
  margin-bottom: 10px;
}

.state {
  padding: 40px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

@media (max-width: 1100px) {
  .price-approval {
    grid-template-columns: minmax(0, 1fr);
  }

  .approval-panel {
    border-top: 1px solid var(--line);
    border-left: 0;
  }
}

@media (max-width: 640px) {
  .groups {
    grid-template-columns: minmax(0, 1fr);
  }

  .group:first-child {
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
