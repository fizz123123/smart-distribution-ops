<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { fetchCompanyItem, fetchCompanyItems } from '@/api/companyItems'
import { fetchCustomerItemMappings } from '@/api/customerItemMappings'
import { fetchCustomerPrices } from '@/api/customerPrices'
import { fetchCustomers } from '@/api/customers'
import { fetchSuppliers } from '@/api/suppliers'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import { unitLabel } from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime, formatMoney } from '@/utils/format'

// 通知鈴鐺：目前只通知「我建的資料被退回」與「我新增的價格被駁回」。
// 後端沒有通知 API，所以由前端查各清單找出來；看過與否記在這台電腦的瀏覽器（localStorage）。
// 規則：點開鈴鐺數字歸零；每則通知從第一次發現起保留 7 天，重新送審後也不會馬上消失。
// 更新時機：進入系統、換頁、點開鈴鐺；不會自動一直刷新。
const KEEP_DAYS = 7
const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const open = ref(false)
const root = ref(null)
const trigger = ref(null)
const isLoading = ref(false)
const store = ref({ items: {}, seen: [] }) // items：key → 通知；seen：看過的 key

const storageKey = () => `notifications:${authStore.user?.id}`

function readStore() {
  try {
    const saved = JSON.parse(localStorage.getItem(storageKey()))
    store.value = saved?.items ? saved : { items: {}, seen: [] }
  } catch {
    store.value = { items: {}, seen: [] }
  }
}

function writeStore() {
  try {
    localStorage.setItem(storageKey(), JSON.stringify(store.value))
  } catch {
    // 瀏覽器不允許儲存（例如無痕模式）時，只是重新整理後會再顯示成沒看過
  }
}

const items = computed(() =>
  Object.values(store.value.items).sort((a, b) => b.foundAt.localeCompare(a.foundAt)),
)
const unseenCount = computed(
  () => items.value.filter((n) => !store.value.seen.includes(n.key)).length,
)

const mine = (record) => record.createdBy === authStore.user?.id
const statusPage = (fetch) => fetch({ status: 'RETURNED', page: 0, size: 100 })

// 找出目前「我建的、被退回」與「我新增、被駁回」的資料。key 含異動時間，同一筆第二次被退回算新通知。
async function findNotifications() {
  const can = (permission) => authStore.hasPermission(permission)
  const found = []
  const returned = (type, label, record, title, to) =>
    found.push({
      key: `${type}:${record.id}:${record.updatedAt}`,
      kind: '被退回',
      label,
      title,
      to,
    })

  const tasks = []
  if (can('CUSTOMER_VIEW')) {
    tasks.push(
      statusPage(fetchCustomers).then((page) =>
        page.content.filter(mine).forEach((c) =>
          returned('CUSTOMER', '客戶', c, `${c.customerCode} ${c.name}`, {
            name: 'customerDetail',
            params: { id: c.id },
          }),
        ),
      ),
    )
  }
  if (can('SUPPLIER_VIEW')) {
    tasks.push(
      statusPage(fetchSuppliers).then((page) =>
        page.content.filter(mine).forEach((s) =>
          returned('SUPPLIER', '供應商', s, `${s.supplierCode} ${s.name}`, {
            name: 'supplierDetail',
            params: { id: s.id },
          }),
        ),
      ),
    )
  }
  if (can('CUSTOMER_ITEM_MAPPING_VIEW')) {
    tasks.push(
      statusPage(fetchCustomerItemMappings).then((page) =>
        page.content.filter(mine).forEach((m) =>
          returned('MAPPING', '客戶料號', m, `${m.customerItemCode}（${m.customer.name}）`, {
            name: 'customerItemMappingDetail',
            params: { id: m.id },
          }),
        ),
      ),
    )
  }
  if (can('COMPANY_ITEM_VIEW')) {
    // 商品清單沒有建立者，被退回的那幾筆再查詳情確認是不是我建的
    tasks.push(
      statusPage(fetchCompanyItems)
        .then((page) => Promise.all(page.content.map((i) => fetchCompanyItem(i.id))))
        .then((details) =>
          details.filter(mine).forEach((i) =>
            returned('COMPANY_ITEM', '商品', i, `${i.itemCode} ${i.name}`, {
              name: 'companyItemDetail',
              params: { id: i.id },
            }),
          ),
        ),
    )
  }
  if (can('CUSTOMER_PRICE_VIEW')) {
    tasks.push(
      Promise.all([
        fetchCustomerPrices({ status: 'REJECTED', page: 0, size: 100 }),
        fetchUnits(),
      ]).then(([page, units]) =>
        page.content.filter(mine).forEach((p) =>
          found.push({
            key: `PRICE:${p.id}`,
            kind: '被駁回',
            label: '客戶價格',
            title: `${p.customerItemCode} ${unitLabel(units, p.pricingUnit)} ${formatMoney(p.unitPriceExcludingTax)}`,
            to: { name: 'customerItemMappingDetail', params: { id: p.customerItemMappingId } },
          }),
        ),
      ),
    )
  }
  // 某一種查不到（例如暫時連線失敗）不影響其他種類
  await Promise.allSettled(tasks)
  return found
}

async function refresh() {
  if (!authStore.user || isLoading.value) return
  isLoading.value = true
  try {
    readStore()
    const now = new Date()
    const found = await findNotifications()
    for (const n of found) {
      if (!store.value.items[n.key]) store.value.items[n.key] = { ...n, foundAt: now.toISOString() }
    }
    // 超過 7 天的通知清掉
    const limit = now.getTime() - KEEP_DAYS * 24 * 60 * 60 * 1000
    for (const [key, n] of Object.entries(store.value.items)) {
      if (new Date(n.foundAt).getTime() < limit) delete store.value.items[key]
    }
    store.value.seen = store.value.seen.filter((key) => store.value.items[key])
    writeStore()
  } finally {
    isLoading.value = false
  }
}

// 點開鈴鐺：先顯示記住的通知並把數字歸零，再重新檢查一次
async function toggle() {
  open.value = !open.value
  if (!open.value) return
  markAllSeen()
  await refresh()
  markAllSeen()
}

function markAllSeen() {
  store.value.seen = Object.keys(store.value.items)
  writeStore()
}

function close(returnFocus = false) {
  open.value = false
  if (returnFocus) trigger.value?.focus()
}

async function go(n) {
  close()
  await nextTick()
  router.push(n.to)
}

function onDocClick(e) {
  if (open.value && root.value && !root.value.contains(e.target)) close()
}

function onKey(e) {
  if (e.key === 'Escape' && open.value) close(true)
}

watch(() => route.fullPath, refresh)
watch(() => authStore.user?.id, refresh)

onMounted(() => {
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onKey)
  refresh()
})
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onKey)
})
</script>

<template>
  <div ref="root" class="bell-wrap">
    <button
      ref="trigger"
      class="icon-btn bell"
      type="button"
      aria-haspopup="true"
      :aria-expanded="open"
      :aria-label="unseenCount ? `通知，${unseenCount} 則未讀` : '通知'"
      @click="toggle"
    >
      <AppIcon name="bell" />
      <em v-if="unseenCount">{{ unseenCount > 99 ? '99+' : unseenCount }}</em>
    </button>

    <div v-if="open" class="panel" role="region" aria-label="通知">
      <div class="head">
        <b>通知</b>
        <span>保留最近 {{ KEEP_DAYS }} 天</span>
      </div>
      <ul v-if="items.length" class="list">
        <li v-for="n in items" :key="n.key">
          <button
            type="button"
            class="item"
            :class="{ unseen: !store.seen.includes(n.key) }"
            @click="go(n)"
          >
            <AppIcon name="ret" :size="18" class="kind-icon" />
            <span class="text">
              <span class="line">
                <span class="label">{{ n.label }}</span
                >{{ n.kind }}
              </span>
              <span class="title">{{ n.title }}</span>
              <span class="time mono">{{ formatDateTime(n.foundAt) }}</span>
            </span>
          </button>
        </li>
      </ul>
      <p v-else class="empty">{{ isLoading ? '檢查中…' : '目前沒有被退回或被駁回的資料' }}</p>
    </div>
  </div>
</template>

<style scoped>
.bell-wrap {
  position: relative;
}

.bell {
  position: relative;
}

.bell em {
  position: absolute;
  top: -2px;
  right: -3px;
  min-width: 18px;
  height: 18px;
  padding: 0 4px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  border: 2px solid #fff;
  background: var(--danger);
  color: #fff;
  font-style: normal;
  font-size: 11px;
  font-weight: 700;
}

.panel {
  position: absolute;
  right: 0;
  top: calc(100% + 8px);
  width: 340px;
  max-height: 420px;
  overflow-y: auto;
  padding: 8px 0;
  background: #fff;
  border-radius: var(--r-xl);
  box-shadow: var(--shadow-pop);
  z-index: 50;
}

.head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 8px 18px 10px;
  border-bottom: 1px solid var(--line);
}

.head b {
  font-size: 15px;
}

.head span {
  font-size: 12px;
  color: var(--ink-3);
}

.list {
  margin: 0;
  padding: 4px 0;
  list-style: none;
}

.item {
  display: flex;
  gap: 12px;
  width: 100%;
  padding: 10px 18px;
  border: 0;
  background: transparent;
  text-align: left;
  color: var(--ink-2);
}

.item:hover,
.item:focus-visible {
  background: #f1f6f7;
  outline: none;
}

.kind-icon {
  flex: none;
  margin-top: 2px;
  color: var(--danger);
}

.text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.line {
  font-size: 13px;
}

.label {
  margin-right: 6px;
  padding: 1px 6px;
  border-radius: var(--r-xs);
  background: var(--accent-soft);
  font-size: 11px;
  font-weight: 600;
  color: var(--accent);
}

.title {
  font-size: 13.5px;
  overflow-wrap: anywhere;
}

.time {
  font-size: 11.5px;
  color: var(--ink-3);
}

.unseen .line,
.unseen .title {
  font-weight: 700;
  color: var(--ink);
}

.empty {
  padding: 24px 18px;
  text-align: center;
  font-size: 13px;
  color: var(--ink-3);
}
</style>
