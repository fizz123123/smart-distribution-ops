<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import {
  createPurchaseOrderBatchDrafts,
  fetchLastPurchasePrice,
  fetchPurchaseOrder,
  fetchPurchaseOrders,
  updatePurchaseOrder,
} from '@/api/purchaseOrders'
import StatusTag from '@/components/StatusTag.vue'
import { formatFactor, unitLabel } from '@/config/companyItems'
import { EDITABLE_PO_STATUSES, purchaseLinesForUpdate } from '@/config/purchaseOrders'
import { formatDate } from '@/utils/format'

// 採購需求的「轉採購單」：勾選的缺料依供應商分組。
// 這家供應商已有草稿或已退回的採購單時，可以選「加入」那一張，或「開新的」；都沒有就直接開新的，不跳這個對話框。
// 開新的：全部一次用批次建立草稿（一家一張，單價由後端帶最近一次核准單價）。
// 加入：每一家各送一次修改（PUT 整份取代，原本的明細照送），新明細的單價查最近一次核准單價。
// 每一次送出各自完整，不會有半張；某一家失敗時其他家照常完成，結果交給父元件顯示，失敗的缺料仍留在採購需求。
// 合併兩張現有草稿後端沒有 API，這裡不做。
const props = defineProps({
  units: { type: Array, default: () => [] },
})
const emit = defineEmits(['done'])

const isOpen = ref(false)
const isLoading = ref(false)
const isSubmitting = ref(false)
const loadError = ref('')
// groups：[{ supplierId, supplierLabel, lines: [{ row, quantity }] }]，由父元件依勾選與供應商分好
const groups = shallowRef([])
const candidates = shallowRef({}) // supplierId → 可加入的採購單詳情（草稿、已退回）
const choices = reactive({}) // supplierId → 0（開新的）或要加入的採購單 id

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

const qtyText = (qty, unit) => `${formatFactor(qty)} ${unitLabel(props.units, unit)}`

/**
 * 父元件按「轉採購單」時呼叫。先查這些供應商可加入的採購單；
 * 有的話跳對話框讓使用者選，都沒有就直接全部開新的。
 */
async function start(nextGroups) {
  groups.value = nextGroups
  candidates.value = {}
  loadError.value = ''
  for (const key of Object.keys(choices)) delete choices[key]
  for (const g of nextGroups) choices[g.supplierId] = 0

  isLoading.value = true
  try {
    // 每家供應商、每種可加入的狀態各查一次，由後端依供應商與狀態篩選
    const supplierIds = [...new Set(nextGroups.map((g) => g.supplierId))]
    const pages = await Promise.all(
      supplierIds.flatMap((supplierId) =>
        EDITABLE_PO_STATUSES.map((status) =>
          fetchPurchaseOrders({ supplierId, status, page: 0, size: 100 }),
        ),
      ),
    )
    const editable = pages.flatMap((p) => p.content)
    const details = await Promise.all(editable.map((po) => fetchPurchaseOrder(po.id)))
    const bySupplier = {}
    for (const d of details) (bySupplier[d.supplier.id] ??= []).push(d)
    candidates.value = bySupplier
  } catch (e) {
    loadError.value = e.message
  } finally {
    isLoading.value = false
  }

  // 查詢失敗或都沒有可加入的：查詢失敗時跳對話框顯示原因，沒有可加入的就直接開新的
  if (loadError.value || Object.keys(candidates.value).length) {
    isOpen.value = true
  } else {
    await submit()
  }
}

// 新加進現有草稿的明細：數量是基準單位，單價查這家供應商最近一次核准單價，查不到留空
async function newLinesOf(group, supplierId) {
  return Promise.all(
    group.lines.map(async ({ row, quantity }) => {
      const price = await fetchLastPurchasePrice({
        supplierId,
        companyItemId: row.companyItemId,
        unit: row.baseUnit,
      }).catch(() => null)
      return {
        companyItemId: row.companyItemId,
        salesOrderLineId: row.salesOrderLineId,
        quantity,
        unit: row.baseUnit,
        unitPriceExcludingTax: price == null ? null : Number(price),
      }
    }),
  )
}

async function submit() {
  isSubmitting.value = true
  const results = []
  const newGroups = groups.value.filter((g) => !choices[g.supplierId])
  const addGroups = groups.value.filter((g) => choices[g.supplierId])

  // 開新的：一次批次建立
  if (newGroups.length) {
    try {
      const created = await createPurchaseOrderBatchDrafts(
        newGroups.flatMap((g) =>
          g.lines.map(({ row, quantity }) => ({
            salesOrderLineId: row.salesOrderLineId,
            supplierId: g.supplierId,
            quantity,
          })),
        ),
      )
      for (const po of created) {
        results.push({ kind: 'new', po, count: po.lines?.length ?? 0 })
      }
    } catch (e) {
      results.push({
        kind: 'new',
        suppliers: newGroups.map((g) => g.supplierLabel),
        error: e.message,
      })
    }
  }

  // 加入現有草稿：每一家各送一次
  for (const g of addGroups) {
    const target = candidates.value[g.supplierId]?.find((po) => po.id === choices[g.supplierId])
    try {
      const saved = await updatePurchaseOrder(target.id, {
        supplierId: target.supplier.id,
        expectedArrivalDate: target.expectedArrivalDate,
        remark: target.remark,
        lines: [...purchaseLinesForUpdate(target), ...(await newLinesOf(g, g.supplierId))],
        version: target.version,
      })
      results.push({ kind: 'add', po: saved, count: g.lines.length })
    } catch (e) {
      results.push({
        kind: 'add',
        po: target,
        suppliers: [g.supplierLabel],
        error: e.message,
      })
    }
  }

  isSubmitting.value = false
  isOpen.value = false
  emit('done', results)
}

defineExpose({ start })
</script>

<template>
  <el-dialog
    v-model="open"
    title="轉採購單"
    width="min(760px, 94vw)"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <p class="lead">
      部分供應商已有草稿或已退回的採購單，可將本次缺料加入既有採購單，或開立新採購單。
    </p>

    <p v-if="isLoading" class="state loading-hint" role="status">載入中…</p>
    <p v-else-if="loadError" class="error" role="alert">{{ loadError }}</p>

    <div v-else class="groups">
      <section
        v-for="g in groups"
        :key="g.supplierId"
        class="group"
        :aria-label="`${g.supplierLabel} 的缺料`"
      >
        <header class="group-head">
          <strong>{{ g.supplierLabel }}</strong>
          <span class="sub">{{ g.lines.length }} 筆缺料</span>
        </header>
        <ul class="new-lines">
          <li v-for="{ row, quantity } in g.lines" :key="row.salesOrderLineId">
            <span class="mono">{{ row.itemCode }}</span>
            {{ qtyText(quantity, row.baseUnit) }}
            <span class="sub">{{ row.soNumber }} #{{ row.lineNo }}</span>
          </li>
        </ul>

        <el-radio-group
          v-if="candidates[g.supplierId]?.length"
          v-model="choices[g.supplierId]"
          class="targets"
          :disabled="isSubmitting"
        >
          <div v-for="po in candidates[g.supplierId]" :key="po.id" class="target">
            <el-radio :value="po.id">
              加入 <span class="mono po-number">{{ po.poNumber }}</span>
              <StatusTag map="po" :code="po.status" />
              <span class="sub">{{ po.createdBy?.name }}・{{ formatDate(po.createdAt) }} 建立</span>
            </el-radio>
            <ul class="existing">
              <li v-for="l in po.lines" :key="l.id">
                <span class="mono">{{ l.itemCode }}</span> {{ qtyText(l.quantity, l.unit) }}
                <span class="sub">
                  {{
                    l.source
                      ? `${l.source.salesOrderNumber} #${l.source.salesOrderLineNo} `
                      : '一般補庫'
                  }}
                </span>
              </li>
              <li v-if="!po.lines.length" class="sub">尚無明細</li>
            </ul>
          </div>
          <div class="target">
            <el-radio :value="0">開立新採購單</el-radio>
          </div>
        </el-radio-group>
        <p v-else class="sub only-new">無可加入的採購單，將開立新採購單。</p>
      </section>
    </div>

    <template #footer>
      <el-button :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button
        type="primary"
        :loading="isSubmitting"
        :disabled="isLoading || Boolean(loadError)"
        @click="submit"
      >
        轉採購單
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.lead {
  margin-bottom: 14px;
  font-size: 15px;
  line-height: 1.7;
  color: var(--ink-2);
}

.groups {
  display: grid;
  gap: 14px;
  max-height: 60vh;
  overflow-y: auto;
}

.group {
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
}

.group-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 16px;
  color: var(--accent-strong);
}

.new-lines,
.existing {
  margin: 6px 0 0;
  padding: 0;
  list-style: none;
  font-size: 14.5px;
  line-height: 1.7;
  color: var(--ink-2);
}

.targets {
  display: grid;
  gap: 8px;
  align-items: start;
  margin-top: 10px;
}

.target {
  padding: 8px 12px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
}

.existing {
  margin-left: 24px;
}

.po-number {
  margin-right: 8px;
}

.sub {
  margin-left: 6px;
  font-size: 13.5px;
  color: var(--ink-3);
}

.only-new {
  margin: 8px 0 0;
}

.state {
  padding: 24px 0;
  text-align: center;
  color: var(--ink-3);
}

.error {
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  font-size: 14px;
  font-weight: 600;
  color: var(--danger);
}
</style>
