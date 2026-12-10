<script setup>
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { fetchGoodsReceipt } from '@/api/goodsReceipts'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime } from '@/utils/format'

// 收貨單詳情（WH-01）：GET /goods-receipts/{id}。收貨建立即過帳，只能查看，不能修改或沖銷。
// 數量用採購單明細的單位；只有合格數量入庫，損壞與規格不符只留在這裡備查。不含採購單價。
const route = useRoute()
const authStore = useAuthStore()
const receiptId = computed(() => Number(route.params.id))
const canViewOrders = authStore.hasPermission('PO_VIEW')

const {
  data: receipt,
  isLoading,
  error,
  reload,
} = useAsync(() => fetchGoodsReceipt(receiptId.value))
const { data: units } = useAsync(fetchUnits)

const qty = (value) => formatFactor(value ?? 0)
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="receipt">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'goodsReceipts' }">收貨單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ receipt.receiptNumber }}</span>
        </nav>
        <h1>
          <span class="mono">{{ receipt.receiptNumber }}</span>
        </h1>
        <p class="notice" role="status">
          <AppIcon name="info" :size="15" />已過帳，收貨紀錄無法修改或刪除；僅合格數量入庫。
        </p>
      </header>

      <section class="card sheet-card" aria-labelledby="sheet-title">
        <div class="info-head">
          <h2 id="sheet-title" class="section-title">收貨內容</h2>
        </div>

        <table class="sheet head-sheet">
          <caption class="sr-only">
            收貨單基本資料
          </caption>
          <colgroup>
            <col class="key" />
            <col />
            <col class="key" />
            <col />
          </colgroup>
          <tbody>
            <tr>
              <th scope="row">採購單</th>
              <td>
                <RouterLink
                  v-if="canViewOrders"
                  :to="{ name: 'purchaseOrderDetail', params: { id: receipt.purchaseOrderId } }"
                  class="doc-link mono"
                >
                  {{ receipt.poNumber }}
                </RouterLink>
                <span v-else class="mono">{{ receipt.poNumber }}</span>
              </td>
              <th scope="row">供應商</th>
              <td>
                {{ receipt.supplierName ?? '—' }}
                <span class="mono sub">{{ receipt.supplierCode }}</span>
              </td>
            </tr>
            <tr>
              <th scope="row">到貨日</th>
              <td class="mono">{{ formatDate(receipt.receivedDate) }}</td>
              <th scope="row">過帳</th>
              <td>
                {{ receipt.postedByName ?? '—' }}
                <span class="mono sub">{{ formatDateTime(receipt.postedAt) }}</span>
              </td>
            </tr>
          </tbody>
        </table>

        <p class="head-note">數量以採購單單位顯示</p>
        <div class="sheet-wrap">
          <table class="sheet">
            <caption class="sr-only">
              收貨明細
            </caption>
            <thead>
              <tr>
                <th scope="col" class="no">#</th>
                <th scope="col">商品</th>
                <th scope="col" class="num">實收</th>
                <th scope="col" class="num">合格（入庫）</th>
                <th scope="col" class="num">損壞</th>
                <th scope="col" class="num">規格不符</th>
                <th scope="col">異常原因</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in receipt.lines" :key="l.id">
                <td class="no mono">{{ l.lineNo }}</td>
                <td>
                  {{ l.itemName }}
                  <span class="mono sub">{{ l.itemCode }}</span>
                </td>
                <td class="num">
                  <span class="mono">{{ qty(l.receivedQuantity) }}</span>
                  {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num accepted">
                  <span class="mono">{{ qty(l.acceptedQuantity) }}</span>
                  {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num" :class="{ exception: Number(l.damagedQuantity) > 0 }">
                  <span class="mono">{{ qty(l.damagedQuantity) }}</span>
                  {{ unitLabel(units, l.unit) }}
                </td>
                <td class="num" :class="{ exception: Number(l.nonconformingQuantity) > 0 }">
                  <span class="mono">{{ qty(l.nonconformingQuantity) }}</span>
                  {{ unitLabel(units, l.unit) }}
                </td>
                <td>{{ l.exceptionReason || '—' }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state page-placeholder">
      <span class="loading-hint">載入中…</span>
    </p>
  </div>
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

.notice {
  display: flex;
  flex-wrap: wrap;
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

.info-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 20px;
  padding-bottom: 16px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--line-soft);
}

.section-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}

/* 收貨內容：格線表格，同採購單內容 */
.sheet-card {
  padding: 20px 24px 22px;
}

.sheet-wrap {
  overflow-x: auto;
}

.sheet {
  width: 100%;
  border-collapse: collapse;
  font-size: 14px;
}

.sheet th,
.sheet td {
  padding: 8px 10px;
  border: 1px solid var(--line);
  color: var(--ink);
  text-align: left;
  overflow-wrap: anywhere;
}

.sheet th {
  font-weight: 500;
  color: var(--ink-3);
}

.head-sheet {
  table-layout: fixed;
}

.head-sheet .key {
  width: 112px;
}

.head-sheet th {
  white-space: nowrap;
}

.head-sheet th,
.sheet thead th {
  background: var(--subtle);
}

.head-sheet td {
  font-weight: 600;
}

.sheet .no {
  width: 44px;
  text-align: center;
}

.sheet .num {
  text-align: right;
  white-space: nowrap;
}

.sheet .accepted {
  font-weight: 700;
  color: var(--success);
}

.sheet .exception {
  font-weight: 700;
  color: var(--danger);
}

.head-note {
  margin: 16px 0 6px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.sub {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--ink-3);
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
  .head-sheet tr {
    display: grid;
    grid-template-columns: 112px minmax(0, 1fr);
  }
}
</style>
