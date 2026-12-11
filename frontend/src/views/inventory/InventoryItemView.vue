<script setup>
import { computed, ref, watch } from 'vue'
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
import InventoryAdjustmentReverseDialog from '@/components/inventory/InventoryAdjustmentReverseDialog.vue'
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

// 後端沒有單一商品的庫存 API：從庫存清單第一頁開始找，找到這個商品或沒有下一頁就停。
// loadedPages 記查到第幾頁，補查調整單其他商品的品名時從下一頁接著找
async function loadBalances() {
  const first = await fetchInventoryBalances({ page: 0, size: 100 })
  const content = [...first.content]
  let n = 1
  while (n < first.totalPages && !content.some((b) => b.companyItemId === itemId.value)) {
    const next = await fetchInventoryBalances({ page: n, size: 100 })
    content.push(...next.content)
    n += 1
  }
  return { ...first, content, loadedPages: n }
}

const { data: balancePage, isLoading, error, reload: reloadBalances } = useAsync(loadBalances)
const { data: units } = useAsync(fetchUnits)

const balances = computed(() => balancePage.value?.content ?? [])
const balance = computed(() => {
  const found = balances.value.find((b) => b.companyItemId === itemId.value)
  return found ? toBalanceRow(found, units.value) : null
})
const unit = computed(() => balance.value?.baseUnitText ?? '')
const isLowStock = computed(() => balance.value?.flags.includes('LOW_STOCK'))

// 異動歷程：後端分頁，一頁 20 筆、最新的在前；換頁只查那一頁
// 來源是庫存調整的，再查調整單取得編號與說明（同一張只查一次）
const TX_PAGE_SIZE = 20
const txPage = ref(1) // el-pagination 從 1 開始，後端從 0 開始
async function loadTransactions() {
  const page = await fetchItemTransactions(itemId.value, {
    page: txPage.value - 1,
    size: TX_PAGE_SIZE,
  })
  const ids = [
    ...new Set(
      page.content
        .filter((t) => ADJUSTMENT_SOURCE_TYPES.includes(t.transactionType))
        .map((t) => t.sourceId),
    ),
  ]
  const adjustments = await Promise.all(ids.map((id) => fetchInventoryAdjustment(id)))
  const itemIds = new Set(adjustments.flatMap((a) => a.lines.map((l) => l.companyItemId)))
  return {
    rows: page.content,
    total: page.totalElements,
    adjustments: new Map(adjustments.map((a) => [a.id, a])),
    extraBalances: await loadMissingBalances(itemIds),
  }
}

// 調整單裡的其他商品可能不在庫存清單第一頁：往後一頁一頁找，找齊或沒有下一頁就停，
// 調整單與更正視窗才能顯示料號與品名（後端的明細只有商品 id）
async function loadMissingBalances(itemIds) {
  const found = []
  const missing = new Set(
    [...itemIds].filter((id) => !balances.value.some((b) => b.companyItemId === id)),
  )
  let n = balancePage.value?.loadedPages ?? 0
  let totalPages = balancePage.value?.totalPages ?? 1
  while (missing.size && n < totalPages) {
    const result = await fetchInventoryBalances({ page: n, size: 100 })
    for (const b of result.content) {
      if (missing.delete(b.companyItemId)) found.push(b)
    }
    totalPages = result.totalPages
    n += 1
  }
  return found
}
// 對話框用：庫存清單第一頁加上另外找到的商品
const knownBalances = computed(() => [
  ...balances.value,
  ...(transactions.value?.extraBalances ?? []),
])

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
// 後端由舊到新給全部的預留與事件，這裡反過來：和異動歷程一樣，最新的在最上面
const reservationRows = computed(() =>
  (reservations.value ?? []).map((r) => ({ ...r, events: [...r.events].reverse() })).reverse(),
)

const adjustmentOf = (t) =>
  ADJUSTMENT_SOURCE_TYPES.includes(t.transactionType)
    ? transactions.value.adjustments.get(t.sourceId)
    : null

function changeTxPage(n) {
  txPage.value = n
  reloadTransactions()
}

// 從調整單的明細連到其他商品時，同一個頁面換商品，要從第一頁重查這個商品的異動與預留
watch(itemId, (id) => {
  txPage.value = 1
  // 新的商品不在已經查到的庫存清單裡，重新往後找
  if (!balances.value.some((b) => b.companyItemId === id)) reloadBalances()
  if (canViewTransactions) reloadTransactions()
  if (canViewReservations) reloadReservations()
})

// 這筆異動的調整單裡、這個商品的那一行明細
const adjustmentLineOf = (t) =>
  adjustmentOf(t)?.lines.find((l) => l.companyItemId === itemId.value) ?? null
// 只有「調整」「期初」能更正（後端 ensureReversible）：更正單本身不能，這一行已經被沖銷過也不能
const canReverseRow = (t) =>
  canAdjust &&
  ['ADJUSTMENT', 'OPENING_BALANCE'].includes(t.transactionType) &&
  !adjustmentOf(t)?.reversalOfId &&
  adjustmentLineOf(t) &&
  !adjustmentLineOf(t).reversedByAdjustmentId

const adjustmentDialog = ref(null)
const reverseDialog = ref(null)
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
          <h2 id="stats-title" class="section-title">庫存數量</h2>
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

      <!-- 預留明細與異動歷程：寬螢幕左右並排，窄螢幕上下排 -->
      <div class="detail-grid" :class="{ single: !(canViewReservations && canViewTransactions) }">
        <!-- 預留明細：每張訂單對這項商品的預留，含已經用完或釋放的紀錄 -->
        <section v-if="canViewReservations" class="card" aria-labelledby="res-title">
          <div class="card-head">
            <h3 id="res-title"><AppIcon name="pin" />預留明細</h3>
          </div>
          <p v-if="reservationsError" class="state error" role="alert">
            {{ reservationsError.message }}
            <button type="button" class="btn" @click="reloadReservations">重新載入</button>
          </p>
          <!-- 後端不分頁，全部列出；固定高度，超過在框裡捲動 -->
          <div v-else class="table-wrap scroll-box" :aria-busy="isLoadingReservations">
            <table class="table">
              <caption class="sr-only">
                預留此商品的訂單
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
                  <td colspan="3" class="state loading-hint">載入中…</td>
                </tr>
                <tr v-for="r in reservationRows" :key="r.id">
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
                    <span v-if="!r.events.length" class="no-events"
                      >核准時無可用庫存，尚未預留</span
                    >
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
                  <td colspan="3" class="state">目前沒有訂單預留此商品</td>
                </tr>
              </tbody>
            </table>
          </div>
          <!-- 底部列：和異動歷程的分頁列同高，內容不貼到圓角 -->
          <div class="panel-foot"></div>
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
          <div v-else class="table-wrap scroll-box" :aria-busy="isLoadingTransactions">
            <table class="table">
              <caption class="sr-only">
                此商品的庫存異動
              </caption>
              <thead>
                <tr>
                  <th scope="col">來源</th>
                  <th scope="col">類型</th>
                  <th scope="col" class="text-right">數量變動</th>
                  <th scope="col">時間</th>
                  <th scope="col" class="action-cell"><span class="sr-only">更正</span></th>
                </tr>
              </thead>
              <tbody>
                <tr v-if="isLoadingTransactions && !transactions">
                  <td colspan="5" class="state loading-hint">載入中…</td>
                </tr>
                <tr v-for="t in transactions?.rows ?? []" :key="t.id">
                  <td class="source">
                    <template v-if="adjustmentOf(t)">
                      <button
                        type="button"
                        class="doc-id doc-link"
                        @click="adjustmentDialog.open(adjustmentOf(t), itemId)"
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
                  <td class="action-cell">
                    <button
                      v-if="canReverseRow(t)"
                      type="button"
                      class="btn-quiet sm"
                      @click="reverseDialog.open(adjustmentOf(t), itemId)"
                    >
                      更正<span class="sr-only">{{ adjustmentOf(t).adjustmentNumber }}</span>
                    </button>
                    <span
                      v-else-if="adjustmentLineOf(t)?.reversedByAdjustmentNumber"
                      class="reversed"
                    >
                      已由
                      <span class="mono">{{ adjustmentLineOf(t).reversedByAdjustmentNumber }}</span>
                      更正
                    </span>
                  </td>
                </tr>
                <tr v-if="transactions && !transactions.rows.length">
                  <td colspan="5" class="state">尚無庫存異動</td>
                </tr>
              </tbody>
            </table>
          </div>
          <!-- 分頁放在底部列靠右；只有一頁也顯示，位置固定 -->
          <div class="panel-foot">
            <el-pagination
              v-if="transactions && !transactionsError"
              :current-page="txPage"
              :page-size="TX_PAGE_SIZE"
              :total="transactions.total"
              :pager-count="5"
              layout="total, prev, pager, next"
              size="small"
              :disabled="isLoadingTransactions"
              @current-change="changeTxPage"
            />
          </div>
        </section>
      </div>
    </template>

    <p v-else-if="isLoading || !balancePage" class="card state page-placeholder">
      <span class="loading-hint">載入中…</span>
    </p>
    <p v-else class="card state">找不到此商品的庫存資料</p>
  </div>

  <InventoryAdjustmentDialog
    ref="adjustmentDialog"
    :balances="knownBalances"
    :units="units ?? []"
  />
  <InventoryAdjustmentReverseDialog
    ref="reverseDialog"
    :balances="knownBalances"
    :units="units ?? []"
    @reversed="handleReversed"
  />
  <InventoryAdjustmentFormDialog ref="formDialog" :units="units ?? []" @saved="handleSaved" />
</template>

<style scoped>
/* 整頁固定在畫面裡不捲（同營運摘要頁的高度）：預留明細、異動歷程撐滿剩下的高度，在卡片裡捲。
   畫面太矮時保留最小高度，整頁才會捲；窄螢幕改上下排，見下方 @media */
.page {
  display: flex;
  flex-direction: column;
  gap: var(--gap);
  height: calc(100vh - 28px);
  min-height: 640px;
  padding-top: 2px;
}

/* 標題與四個數字維持原本高度，只有下面兩張卡伸縮 */
.page-head,
.stats-card {
  flex: none;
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

/* 預留明細、異動歷程：寬螢幕左右各一半，窄螢幕上下排 */
.detail-grid {
  display: grid;
  flex: 1;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  grid-template-rows: minmax(0, 1fr);
  gap: var(--gap);
  min-height: 0;
}

/* 兩張卡片撐滿剩下的高度、一樣高，內容在卡片裡往下捲 */
.detail-grid > .card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}

/* 只有其中一個權限時，那一塊撐滿 */
.detail-grid.single {
  grid-template-columns: minmax(0, 1fr);
}

/* 窄螢幕：兩張卡上下排，改成整頁往下捲，每張卡給固定高度在卡片裡捲 */
@media (max-width: 1100px) {
  .page {
    height: auto;
  }

  .detail-grid {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: none;
  }

  .detail-grid > .card {
    height: 480px;
  }
}

/* 兩張卡片的底部列：灰線加固定高度，預留明細是空的，異動歷程放分頁 */
.panel-foot {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: flex-end;
  min-height: 41px;
  padding: 0 16px;
  border-top: 1px solid var(--line-soft);
}

/* 表格佔滿卡片剩下的高度，超過在框裡捲動，不把整頁撐長；表頭固定在上面 */
.scroll-box {
  flex: 1;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
}

.scroll-box thead th {
  position: sticky;
  top: 0;
  z-index: 1;
}

.source {
  max-width: 320px;
}

.action-cell {
  width: 1%;
  text-align: right;
  white-space: nowrap;
}

.btn-quiet.sm {
  padding: 4px 12px;
  border: 1px solid var(--line);
  font-size: 12.5px;
  color: var(--danger);
  white-space: nowrap;
}

.reversed {
  font-size: 12px;
  color: var(--ink-3);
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
