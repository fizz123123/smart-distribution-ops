<script setup>
import { computed, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  fetchInventoryAdjustment,
  fetchInventoryBalances,
  fetchItemReservations,
  fetchItemTransactions,
} from '@/api/inventory'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import InventoryAdjustmentDialog from '@/components/inventory/InventoryAdjustmentDialog.vue'
import InventoryAdjustmentFormDialog from '@/components/inventory/InventoryAdjustmentFormDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor } from '@/config/companyItems'
import {
  ADJUSTMENT_SOURCE_TYPES,
  TRANSACTION_TYPE_LABELS,
  formatChange,
  reservationEventChange,
  reservationEventLabel,
  toBalanceRow,
} from '@/config/inventory'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'
import { notify } from '@/utils/notify'

// 商品庫存（WH-02）：庫存數字、預留明細、異動歷程。數量全部是庫存基準單位。
// 後端沒有單一商品的庫存 API，數字從庫存清單找出這一筆；預留與異動各有權限，沒有權限就不顯示該區塊。
// 後端只給操作者 id，所以不顯示操作者。
const route = useRoute()
const authStore = useAuthStore()
const itemId = computed(() => Number(route.params.id))

const canViewTransactions = authStore.hasPermission('INVENTORY_TRANSACTION_VIEW')
const canViewReservations = authStore.hasPermission('INVENTORY_RESERVATION_VIEW')
const canViewOrders = authStore.hasPermission('SO_VIEW')
const canAdjust = authStore.hasPermission('INVENTORY_ADJUSTMENT_POST')

const {
  data: balancePage,
  isLoading,
  error,
  reload: reloadBalances,
} = useAsync(() => fetchInventoryBalances({ page: 0, size: 100 }))
const { data: units } = useAsync(fetchUnits)

const balances = computed(() => balancePage.value?.content ?? [])
const balance = computed(() => {
  const found = balances.value.find((b) => b.companyItemId === itemId.value)
  return found ? toBalanceRow(found, units.value) : null
})
const unit = computed(() => balance.value?.baseUnitText ?? '')
const isLowStock = computed(() => balance.value?.flags.includes('LOW_STOCK'))

// 異動歷程：來源是庫存調整的，再查調整單取得編號與說明（同一張只查一次）
async function loadTransactions() {
  const page = await fetchItemTransactions(itemId.value, { page: 0, size: 100 })
  const ids = [
    ...new Set(
      page.content
        .filter((t) => ADJUSTMENT_SOURCE_TYPES.includes(t.transactionType))
        .map((t) => t.sourceId),
    ),
  ]
  const adjustments = await Promise.all(ids.map((id) => fetchInventoryAdjustment(id)))
  return { rows: page.content, adjustments: new Map(adjustments.map((a) => [a.id, a])) }
}

const {
  data: transactions,
  isLoading: isLoadingTransactions,
  error: transactionsError,
  reload: reloadTransactions,
} = useAsync(loadTransactions, { immediate: canViewTransactions })

const {
  data: reservations,
  isLoading: isLoadingReservations,
  error: reservationsError,
  reload: reloadReservations,
} = useAsync(() => fetchItemReservations(itemId.value), { immediate: canViewReservations })

const adjustmentOf = (t) =>
  ADJUSTMENT_SOURCE_TYPES.includes(t.transactionType)
    ? transactions.value.adjustments.get(t.sourceId)
    : null

const adjustmentDialog = ref(null)
const formDialog = ref(null)

// 過帳後同樣重抓庫存數字與異動
function handleSaved(saved) {
  notify.success(`${saved.adjustmentNumber} 已過帳`)
  reloadBalances()
  if (canViewTransactions) reloadTransactions()
}

// 更正後庫存數字與異動都變了；調整不影響預留，預留明細不用重抓
function handleReversed(original, created) {
  notify.success(`${original.adjustmentNumber} 已更正，更正單為 ${created.adjustmentNumber}`)
  reloadBalances()
  reloadTransactions()
}

const STATS = [
  { key: 'onHandQty', label: '實體數量' },
  { key: 'reservedQty', label: '有效預留' },
  { key: 'availableQty', label: '可用庫存' },
  { key: 'safetyStockBaseQty', label: '安全庫存' },
]
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reloadBalances">重新載入</button>
    </p>

    <template v-else-if="balance">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'inventory' }">庫存查詢</RouterLink>
          <span aria-hidden="true">›</span>
          <span aria-current="page">商品庫存</span>
        </nav>
        <h1>
          {{ balance.name }}
          <span class="mono code">{{ balance.itemCode }}</span>
          <StatusTag v-if="isLowStock" map="flag" code="LOW_STOCK" />
        </h1>
        <p v-if="isLowStock" class="notice danger" role="status">
          <AppIcon name="alert" :size="15" />可用庫存低於安全庫存，請採購評估是否補貨。
        </p>
      </header>

      <!-- 庫存數字：可用＝實體－預留 -->
      <section class="card stats-card" aria-labelledby="stats-title">
        <div class="stats-head">
          <h2 id="stats-title" class="section-title">庫存數字</h2>
          <button
            v-if="canAdjust"
            type="button"
            class="btn btn-primary"
            @click="formDialog.open(balance.companyItemId)"
          >
            <span class="lead"><AppIcon name="plus" :size="15" />庫存調整</span>
          </button>
        </div>
        <dl class="stats">
          <div
            v-for="s in STATS"
            :key="s.key"
            :class="{ low: s.key === 'availableQty' && isLowStock }"
          >
            <dt>{{ s.label }}</dt>
            <dd>
              <span class="mono value">{{ formatFactor(balance[s.key]) }}</span>
              <span class="unit">{{ unit }}</span>
            </dd>
          </div>
        </dl>
        <p class="head-note">可用庫存＝實體數量－有效預留，數量為庫存基準單位</p>
      </section>

      <!-- 預留明細：每張訂單對這項商品的預留，含已經用完或釋放的紀錄 -->
      <section v-if="canViewReservations" class="card" aria-labelledby="res-title">
        <div class="card-head">
          <h3 id="res-title"><AppIcon name="pin" />預留明細</h3>
        </div>
        <p v-if="reservationsError" class="state error" role="alert">
          {{ reservationsError.message }}
          <button type="button" class="btn" @click="reloadReservations">重新載入</button>
        </p>
        <div v-else class="table-wrap" :aria-busy="isLoadingReservations">
          <table class="table">
            <caption class="sr-only">
              預留這項商品的訂單
            </caption>
            <thead>
              <tr>
                <th scope="col">訂單</th>
                <th scope="col">預留紀錄</th>
                <th scope="col" class="text-right">目前有效預留</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="isLoadingReservations && !reservations">
                <td colspan="3" class="state">載入中…</td>
              </tr>
              <tr v-for="r in reservations ?? []" :key="r.id">
                <td>
                  <RouterLink
                    v-if="canViewOrders"
                    :to="{ name: 'salesOrderDetail', params: { id: r.salesOrderId } }"
                    class="doc-id doc-link"
                  >
                    {{ r.salesOrderNumber }}
                  </RouterLink>
                  <span v-else class="doc-id">{{ r.salesOrderNumber }}</span>
                </td>
                <td>
                  <!-- 核准時沒有可用庫存，後端仍建立 0 數量的預留，但沒有任何事件 -->
                  <span v-if="!r.events.length" class="no-events">核准時無可用庫存，尚未預留</span>
                  <ul v-else class="events">
                    <li v-for="e in r.events" :key="e.id">
                      <span class="mono time">{{ formatDateTime(e.occurredAt) }}</span>
                      <span>{{ reservationEventLabel(e) }}</span>
                      <span
                        class="mono"
                        :class="reservationEventChange(e) > 0 ? 'plus' : 'minus'"
                        >{{ formatChange(reservationEventChange(e)) }}</span
                      >
                    </li>
                  </ul>
                </td>
                <td class="num">
                  <span class="mono">{{ formatFactor(r.openQty) }}</span> {{ unit }}
                </td>
              </tr>
              <tr v-if="reservations && !reservations.length">
                <td colspan="3" class="state">目前沒有訂單預留這項商品</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- 異動歷程：最新的在前；調整類的來源可以點開看調整單 -->
      <section v-if="canViewTransactions" class="card" aria-labelledby="tx-title">
        <div class="card-head">
          <h3 id="tx-title"><AppIcon name="activity" />異動歷程</h3>
        </div>
        <p v-if="transactionsError" class="state error" role="alert">
          {{ transactionsError.message }}
          <button type="button" class="btn" @click="reloadTransactions">重新載入</button>
        </p>
        <div v-else class="table-wrap" :aria-busy="isLoadingTransactions">
          <table class="table">
            <caption class="sr-only">
              這項商品的庫存異動
            </caption>
            <thead>
              <tr>
                <th scope="col">來源</th>
                <th scope="col">類型</th>
                <th scope="col" class="text-right">數量變動</th>
                <th scope="col">時間</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="isLoadingTransactions && !transactions">
                <td colspan="4" class="state">載入中…</td>
              </tr>
              <tr v-for="t in transactions?.rows ?? []" :key="t.id">
                <td class="source">
                  <template v-if="adjustmentOf(t)">
                    <button
                      type="button"
                      class="doc-id doc-link"
                      @click="adjustmentDialog.open(adjustmentOf(t))"
                    >
                      {{ adjustmentOf(t).adjustmentNumber }}
                    </button>
                    <span class="sub ellipsis" :title="adjustmentOf(t).description">{{
                      adjustmentOf(t).description
                    }}</span>
                  </template>
                  <template v-else>—</template>
                </td>
                <td>{{ TRANSACTION_TYPE_LABELS[t.transactionType] ?? t.transactionType }}</td>
                <td class="num">
                  <span class="mono" :class="Number(t.quantityChange) > 0 ? 'plus' : 'minus'">{{
                    formatChange(t.quantityChange)
                  }}</span>
                  {{ unit }}
                </td>
                <td class="date">{{ formatDateTime(t.occurredAt) }}</td>
              </tr>
              <tr v-if="transactions && !transactions.rows.length">
                <td colspan="4" class="state">還沒有庫存異動</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <p v-else-if="isLoading || !balancePage" class="card state">載入中…</p>
    <p v-else class="card state">找不到這項商品的庫存資料</p>
  </div>

  <InventoryAdjustmentDialog
    ref="adjustmentDialog"
    :balances="balances"
    :units="units ?? []"
    @reversed="handleReversed"
  />
  <InventoryAdjustmentFormDialog ref="formDialog" :units="units ?? []" @saved="handleSaved" />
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

.notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--accent);
}

.notice.danger {
  color: var(--danger);
}

.notice .icon {
  flex: none;
}

/* 庫存數字：四格並排，窄螢幕兩格一排 */
.stats-card {
  padding: 18px 24px 16px;
}

.stats-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 20px;
  padding-bottom: 14px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--line-soft);
}

.section-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

.lead {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  margin: 0;
}

.stats > div {
  padding: 0 20px;
}

.stats > div:first-child {
  padding-left: 0;
}

.stats > div + div {
  border-left: 1px solid var(--line);
}

.stats dt {
  font-size: 12px;
  color: var(--ink-3);
}

.stats dd {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin: 4px 0 0;
}

.stats .value {
  font-size: 24px;
  font-weight: 700;
  color: var(--ink);
}

.stats .unit {
  font-size: 13px;
  color: var(--ink-3);
}

.stats .low .value {
  color: var(--danger);
}

.head-note {
  margin-top: 14px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.table th:first-child,
.table td:first-child {
  padding-left: 20px;
}

.table th:last-child,
.table td:last-child {
  padding-right: 20px;
}

.events {
  display: grid;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
}

.no-events {
  font-size: 13px;
  color: var(--ink-3);
}

.events li {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
}

.events .time {
  color: var(--ink-3);
}

.plus {
  color: var(--success);
}

.minus {
  color: var(--danger);
}

.source {
  max-width: 320px;
}

.source .sub {
  display: block;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.state {
  padding: 32px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

.state.error {
  color: var(--danger);
}

@media (max-width: 640px) {
  .stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    row-gap: 14px;
  }

  .stats > div:nth-child(odd) {
    padding-left: 0;
    border-left: 0;
  }
}
</style>
