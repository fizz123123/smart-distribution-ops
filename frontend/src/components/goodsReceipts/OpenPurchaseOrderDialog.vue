<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'

import { fetchGoodsReceipts } from '@/api/goodsReceipts'
import StatusTag from '@/components/StatusTag.vue'
import { useAsync } from '@/composables/useAsync'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { isOverdue, openLines } from '@/config/goodsReceipts'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime } from '@/utils/format'

// 待收明細對話框（WH-01）：從待收貨清單點 PO 編號打開；父元件用 ref 呼叫 open(po)。
// 採購單的資料直接用待收貨清單那一列（後端沒有查單一張待收貨的 API，倉管也不能查看採購單），
// 不含單價。下面列出此採購單的收貨紀錄；倉管可以從這裡按［驗收入庫］。
defineProps({
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['receive'])

const authStore = useAuthStore()
const canPost = authStore.hasPermission('GOODS_RECEIPT_POST')

const isOpen = ref(false)
const po = shallowRef(null)

const {
  data: receiptPage,
  isLoading: isLoadingReceipts,
  error: receiptError,
  reload: loadReceipts,
} = useAsync(() => fetchGoodsReceipts({ purchaseOrderId: po.value.id, page: 0, size: 100 }), {
  immediate: false,
})

const canReceive = computed(() => canPost && openLines(po.value).length > 0)

function openDialog(value) {
  po.value = value
  receiptPage.value = null
  isOpen.value = true
  loadReceipts()
}

function receive() {
  isOpen.value = false
  emit('receive', po.value)
}

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog v-model="isOpen" width="760px" append-to-body>
    <template #header>
      <h2 class="title">
        待收明細
        <span class="mono code">{{ po?.poNumber }}</span>
        <StatusTag v-if="po" map="po" :code="po.status" />
      </h2>
    </template>

    <template v-if="po">
      <dl class="pairs">
        <div>
          <dt>供應商</dt>
          <dd>
            {{ po.supplierName ?? '—' }} <span class="mono sub">{{ po.supplierCode }}</span>
          </dd>
        </div>
        <div>
          <dt>預計到貨日</dt>
          <dd class="nums">
            <span :class="{ overdue: isOverdue(po) }">{{
              formatDate(po.expectedArrivalDate)
            }}</span>
            <StatusTag v-if="isOverdue(po)" map="flag" code="OVERDUE" />
          </dd>
        </div>
      </dl>

      <div class="table-wrap">
        <table class="table lines-table">
          <caption class="sr-only">
            此採購單的明細與未結數量
          </caption>
          <thead>
            <tr>
              <th scope="col">#</th>
              <th scope="col">商品</th>
              <th scope="col" class="text-right">訂購</th>
              <th scope="col" class="text-right">已合格入庫</th>
              <th scope="col" class="text-right">未結</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="l in po.lines" :key="l.purchaseOrderLineId">
              <td class="mono">{{ l.lineNo }}</td>
              <td>
                <span class="mono">{{ l.itemCode }}</span>
                <span class="sub">{{ l.itemName }}</span>
              </td>
              <td class="num">
                <span class="mono">{{ formatFactor(l.quantity) }}</span>
                {{ unitLabel(units, l.unit) }}
              </td>
              <td class="num">
                <span class="mono">{{ formatFactor(l.acceptedQuantity) }}</span>
                {{ unitLabel(units, l.unit) }}
              </td>
              <td class="num" :class="{ open: Number(l.openQuantity) > 0 }">
                <span class="mono">{{ formatFactor(l.openQuantity) }}</span>
                {{ unitLabel(units, l.unit) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <h3 class="sub-title">收貨紀錄</h3>
      <p v-if="receiptError" class="load-error" role="alert">
        {{ receiptError.message }}
        <button type="button" class="btn" @click="loadReceipts">重新載入</button>
      </p>
      <div v-else class="table-wrap" :aria-busy="isLoadingReceipts">
        <table class="table">
          <caption class="sr-only">
            此採購單的收貨紀錄
          </caption>
          <thead>
            <tr>
              <th scope="col">收貨編號</th>
              <th scope="col">到貨日</th>
              <th scope="col">過帳人</th>
              <th scope="col">過帳時間</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in receiptPage?.content ?? []" :key="r.id">
              <td>
                <RouterLink
                  :to="{ name: 'goodsReceiptDetail', params: { id: r.id } }"
                  class="doc-link mono"
                >
                  {{ r.receiptNumber }}
                </RouterLink>
              </td>
              <td class="mono">{{ formatDate(r.receivedDate) }}</td>
              <td>{{ r.postedByName ?? '—' }}</td>
              <td class="mono">{{ formatDateTime(r.postedAt) }}</td>
            </tr>
            <tr v-if="isLoadingReceipts && !receiptPage">
              <td colspan="4" class="state loading-hint">載入中…</td>
            </tr>
            <tr v-else-if="receiptPage && !receiptPage.content.length">
              <td colspan="4" class="state">尚無收貨紀錄</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <template #footer>
      <el-button @click="isOpen = false">關閉</el-button>
      <el-button v-if="canReceive" type="primary" @click="receive">驗收入庫</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 700;
  color: var(--ink);
}

.title .code {
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
}

.pairs {
  display: grid;
  gap: 10px;
  margin: 0 0 16px;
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
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 14px;
  color: var(--ink);
  overflow-wrap: anywhere;
}

.nums {
  font-variant-numeric: tabular-nums;
}

.overdue {
  font-weight: 700;
  color: var(--danger);
}

.table-wrap {
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

/* 明細的欄與欄之間用灰線分開，同採購單的收貨進度 */
.lines-table th + th,
.lines-table td + td {
  border-left: 1px solid var(--line-soft);
}

.sub {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ink-3);
}

.num {
  text-align: right;
  white-space: nowrap;
}

.open {
  font-weight: 700;
  color: var(--accent-strong);
}

.sub-title {
  margin: 18px 0 8px;
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}

.state {
  padding: 20px 14px !important;
  text-align: center;
  color: var(--ink-3);
}

.load-error {
  font-size: 13px;
  color: var(--danger);
}
</style>
