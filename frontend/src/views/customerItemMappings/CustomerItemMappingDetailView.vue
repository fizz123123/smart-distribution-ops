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
import { fetchCustomerPrices, revokeCustomerPrice } from '@/api/customerPrices'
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
import NewPriceDialog from '@/components/customerItemMappings/NewPriceDialog.vue'
import PriceProgress from '@/components/customerItemMappings/PriceProgress.vue'
import { useAsync } from '@/composables/useAsync'
import { requestedPeriodText, standardPriceText, unitLabel } from '@/config/companyItems'
import { customerItemMappingActions, priceNote, priceText } from '@/config/customerItemMappings'
import { useAuthStore } from '@/stores/auth'
import { formatMoney } from '@/utils/format'
import { notify } from '@/utils/notify'

// 客戶料號詳情（MDM-03）：基本資料、目前生效價格、價格歷史。
// 依「狀態＋權限」決定可用操作，規則和清單的「⋯」選單共用 customerItemMappingActions。
// 價格掛在客戶料號底下：客戶料號啟用中才能新增；新增後直接送覆核，不能修改，只能撤銷或再新增。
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
const {
  data: pricePage,
  isLoading: isPriceLoading,
  error: priceError,
  reload: reloadPrices,
} = useAsync(() =>
  // 依狀態排（後端排序，依狀態代碼字母）：生效中、待覆核、已駁回、已取代、已撤銷
  fetchCustomerPrices({
    customerItemMappingId: mappingId.value,
    sort: 'status,asc',
    page: 0,
    size: 100,
  }),
)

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
const prices = computed(() => pricePage.value?.content ?? [])
const activePrices = computed(() => prices.value.filter((p) => p.status === 'ACTIVE'))
const pendingPrices = computed(() => prices.value.filter((p) => p.status === 'PENDING_REVIEW'))

const formDialog = ref(null)
const priceDialog = ref(null)

const statusNotice = computed(() => {
  switch (mapping.value?.status) {
    case 'DRAFT':
      return '這是草稿，資料確認後請送審。'
    case 'PENDING_APPROVAL':
      return '等待業務主管核准。核准前不能修改，核准後才能設定價格。'
    case 'ACTIVE':
      return '已啟用的客戶料號不能修改；如需更正，請停用後重新建立。'
    case 'INACTIVE':
      return '已停用：新訂單不能選用這個客戶料號，舊訂單與價格歷史都保留。'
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
      () => reloadPrices(),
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
          @decided="reloadPrices"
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

      <section class="card" aria-labelledby="prices-title">
        <div class="card-head">
          <div class="title-group">
            <h3 id="prices-title"><AppIcon name="tag" />價格</h3>
            <span class="head-note">
              目前生效：<b v-if="activePrices.length">{{
                activePrices.map((p) => priceText(p, units)).join('、')
              }}</b
              ><template v-else>沒有客戶價格，訂單會用標準售價</template>（未稅）
            </span>
          </div>
          <button
            v-if="actions.createPrice && mapping.status === 'ACTIVE'"
            type="button"
            class="btn btn-primary"
            :disabled="!companyItem"
            @click="priceDialog.openCreate()"
          >
            <span class="lead"><AppIcon name="plus" :size="15" />新增價格</span>
          </button>
          <span v-else-if="actions.createPrice" class="head-note">客戶料號啟用後才能新增價格</span>
        </div>

        <p v-if="priceError" class="state error" role="alert">
          {{ priceError.message }}
          <button type="button" class="btn" @click="reloadPrices">重新載入</button>
        </p>
        <div v-else class="table-wrap" :aria-busy="isPriceLoading">
          <table class="table">
            <caption class="sr-only">
              價格歷史
            </caption>
            <colgroup>
              <!-- 計價單位、單價、狀態等寬；進度條較寬並跟著畫面伸縮；備註拿剩下的 -->
              <col style="width: 13%" />
              <col style="width: 13%" />
              <col style="width: 13%" />
              <col style="width: 38%" />
              <col />
              <col style="width: 96px" />
            </colgroup>
            <thead>
              <tr>
                <th scope="col">計價單位</th>
                <th scope="col" class="price-cell">未稅單價</th>
                <th scope="col">狀態</th>
                <th scope="col">進度</th>
                <th scope="col">備註</th>
                <th scope="col"><span class="sr-only">操作</span></th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="isPriceLoading && !pricePage">
                <td colspan="6" class="state">載入中…</td>
              </tr>
              <tr v-for="p in prices" :key="p.id">
                <td>{{ unitLabel(units, p.pricingUnit) }}</td>
                <td class="price-cell mono">{{ formatMoney(p.unitPriceExcludingTax) }}</td>
                <td><StatusTag map="price" :code="p.status" /></td>
                <td><PriceProgress :price="p" /></td>
                <td class="note-cell">{{ priceNote(p) || '—' }}</td>
                <td class="action-cell">
                  <button
                    v-if="p.status === 'ACTIVE' && actions.revokePrice"
                    type="button"
                    class="btn-quiet sm"
                    @click="open('revoke', p)"
                  >
                    撤銷<span class="sr-only">{{ priceText(p, units) }}</span>
                  </button>
                </td>
              </tr>
              <tr v-if="!isPriceLoading && pricePage && !prices.length">
                <td colspan="6" class="state">還沒有任何價格</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <ApprovalHistorySection
        ref="historySection"
        target-type="CUSTOMER_ITEM_MAPPING"
        :target-id="mapping.id"
        :created-at="mapping.createdAt"
      />
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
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

.card-head .head-note b {
  color: var(--ink);
}

.title-group {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 14px;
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

.head-note {
  font-size: 12.5px;
  color: var(--ink-3);
}

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}

/* 單價置中，落在計價單位和狀態中間 */
.table .price-cell {
  text-align: center;
}

.subject-note {
  margin-left: 12px;
  font-size: 13px;
  font-weight: 400;
  color: var(--ink-3);
}

.note-cell {
  font-size: 12.5px;
  color: var(--ink-3);
}

.action-cell {
  text-align: right;
  padding-right: 20px !important;
}

.btn-quiet.sm {
  padding: 4px 12px;
  border: 1px solid var(--line);
  font-size: 12.5px;
  color: var(--danger);
  white-space: nowrap;
}

.link-btn.danger {
  margin-left: 0;
  color: var(--danger);
}

.state {
  padding: 40px 14px;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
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
