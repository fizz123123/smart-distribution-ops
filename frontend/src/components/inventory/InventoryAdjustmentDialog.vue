<script setup>
import { computed, ref, shallowRef } from 'vue'

import { reverseInventoryAdjustment } from '@/api/inventory'
import ReasonDialog from '@/components/ReasonDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import { unitLabel } from '@/config/companyItems'
import { ADJUSTMENT_REASON_LABELS, formatChange } from '@/config/inventory'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/format'

// 庫存調整詳情對話框：從商品的異動歷程點調整編號打開；父元件用 ref 呼叫 open(adjustment)。
// 調整過帳後不能修改；登錄錯誤時由倉管主管「更正」：整張反向，原調整變成已更正（D-010）。
// 更正紀錄本身不能再更正，要另建一張新的調整。
const props = defineProps({
  // 庫存清單的餘額列，用來把明細的商品 id 換成料號與品名
  balances: { type: Array, default: () => [] },
  units: { type: Array, default: () => [] },
})

const emit = defineEmits(['reversed'])

const authStore = useAuthStore()

const isOpen = ref(false)
const adjustment = shallowRef(null)

const isReversing = ref(false)
const reverseOpen = ref(false)
const reverseError = shallowRef(null)

const canReverse = computed(
  () =>
    authStore.hasPermission('INVENTORY_ADJUSTMENT_POST') &&
    adjustment.value?.status === 'POSTED' &&
    !adjustment.value?.reversalOfId,
)

const itemOf = (companyItemId) => props.balances.find((b) => b.companyItemId === companyItemId)

function openDialog(value) {
  adjustment.value = value
  isOpen.value = true
}

function openReverse() {
  reverseError.value = null
  reverseOpen.value = true
}

async function confirmReverse(reason) {
  isReversing.value = true
  reverseError.value = null
  try {
    const created = await reverseInventoryAdjustment(adjustment.value.id, {
      reason,
      version: adjustment.value.version,
    })
    reverseOpen.value = false
    isOpen.value = false
    emit('reversed', adjustment.value, created)
  } catch (e) {
    reverseError.value = e
  } finally {
    isReversing.value = false
  }
}

defineExpose({ open: openDialog })
</script>

<template>
  <el-dialog v-model="isOpen" width="620px" append-to-body>
    <template #header>
      <h2 class="title">
        庫存調整
        <span class="mono code">{{ adjustment?.adjustmentNumber }}</span>
        <StatusTag v-if="adjustment" map="adjustment" :code="adjustment.status" />
      </h2>
    </template>

    <template v-if="adjustment">
      <dl class="pairs">
        <div>
          <dt>類型</dt>
          <dd>{{ ADJUSTMENT_REASON_LABELS[adjustment.reasonType] ?? adjustment.reasonType }}</dd>
        </div>
        <div>
          <dt>過帳時間</dt>
          <dd class="nums">{{ formatDateTime(adjustment.postedAt) }}</dd>
        </div>
        <div>
          <dt>說明</dt>
          <dd>{{ adjustment.description }}</dd>
        </div>
      </dl>

      <div class="table-wrap">
        <table class="table">
          <caption class="sr-only">
            調整的商品與數量
          </caption>
          <thead>
            <tr>
              <th scope="col">公司料號・品名</th>
              <th scope="col" class="text-right">數量變動</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="l in adjustment.lines" :key="l.companyItemId">
              <td>
                <span class="mono">{{ itemOf(l.companyItemId)?.itemCode ?? '—' }}</span>
                <span class="sub">{{ itemOf(l.companyItemId)?.name }}</span>
              </td>
              <td class="num">
                <span class="mono" :class="Number(l.quantityChangeBase) > 0 ? 'plus' : 'minus'">{{
                  formatChange(l.quantityChangeBase)
                }}</span>
                {{ unitLabel(units, itemOf(l.companyItemId)?.baseUnit) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <p v-if="adjustment.status === 'REVERSED'" class="note">
        這張調整已經更正過，數量已由更正單反向扣回。
      </p>
    </template>

    <template #footer>
      <el-button @click="isOpen = false">關閉</el-button>
      <el-button v-if="canReverse" type="danger" plain @click="openReverse">更正</el-button>
    </template>
  </el-dialog>

  <ReasonDialog
    v-model:open="reverseOpen"
    :title="`更正 ${adjustment?.adjustmentNumber ?? ''}`"
    description="更正會新增一張數量相反的調整，這張調整變成「已更正」。過帳後的調整不能直接修改。"
    confirm-label="確認更正"
    placeholder="請說明為什麼要更正，例如數量登錄錯誤"
    danger
    :maxlength="400"
    :is-submitting="isReversing"
    :error="reverseError"
    @confirm="confirmReverse"
  />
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
  color: var(--ink);
  overflow-wrap: anywhere;
}

.nums {
  font-variant-numeric: tabular-nums;
}

.table-wrap {
  border: 1px solid var(--line-soft);
  border-radius: var(--r-md);
}

.sub {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ink-3);
}

.plus {
  color: var(--success);
}

.minus {
  color: var(--danger);
}

.note {
  margin-top: 12px;
  font-size: 12.5px;
  color: var(--ink-3);
}
</style>
