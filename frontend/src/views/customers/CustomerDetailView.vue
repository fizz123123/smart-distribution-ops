<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  activateCustomer,
  changePaymentTerm,
  deactivateCustomer,
  fetchCustomer,
  submitCustomer,
} from '@/api/customers'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import CustomerFormDialog from '@/components/customers/CustomerFormDialog.vue'
import CustomerItemsSection from '@/components/customers/CustomerItemsSection.vue'
import CustomerReasonDialogs from '@/components/customers/CustomerReasonDialogs.vue'
import { useAsync } from '@/composables/useAsync'
import { customerActions, paymentTermLabel } from '@/config/customers'
import { useAuthStore } from '@/stores/auth'
import { formatDate } from '@/utils/format'
import { notify } from '@/utils/notify'

// 客戶詳情（MDM-01）：基本資料、操作按鈕、料號與價格。
// 依「狀態＋權限」決定可用操作，規則和清單的「⋯」選單共用 customerActions。
const route = useRoute()
const authStore = useAuthStore()
const customerId = computed(() => Number(route.params.id))

const { data: customer, isLoading, error, reload } = useAsync(() => fetchCustomer(customerId.value))

const actions = computed(() => customerActions(customer.value, authStore))
const canViewItems = computed(() => authStore.hasPermission('CUSTOMER_ITEM_MAPPING_VIEW'))

const formDialog = ref(null)

const statusNotice = computed(() => {
  switch (customer.value?.status) {
    case 'DRAFT':
      return '這是草稿，資料確認後請送審。'
    case 'PENDING_APPROVAL':
      return '等待業務主管核准。核准前不能修改，核准後才能在訂單中選用。'
    case 'INACTIVE':
      return '已停用：新訂單不能選用這位客戶，舊訂單與歷史資料都保留。'
    default:
      return ''
  }
})

// 對話框與命令
const openDialog = ref('') // deactivate、activate、paymentTerm
const paymentTerm = ref('DUE_0')
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(name) {
  commandError.value = null
  if (name === 'paymentTerm') paymentTerm.value = customer.value.paymentTerm
  openDialog.value = name
}

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    customer.value = await command()
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => customer.value.version

async function handleSubmit() {
  await run(
    () => submitCustomer(customerId.value, { version: version() }),
    `${customer.value.customerCode} 已送審，等待業務主管核准`,
  )
  if (commandError.value) notify.error(commandError.value.message)
}

function handleConfirm(name, reason) {
  if (name === 'deactivate') {
    run(() => deactivateCustomer(customerId.value, { reason, version: version() }), '客戶已停用')
  } else if (name === 'activate') {
    run(() => activateCustomer(customerId.value, { reason, version: version() }), '客戶已重新啟用')
  } else if (name === 'paymentTerm') {
    run(
      () =>
        changePaymentTerm(customerId.value, {
          paymentTerm: paymentTerm.value,
          reason,
          version: version(),
        }),
      '付款條件已更新',
    )
  }
}

function handleSaved(saved) {
  customer.value = saved
  notify.success('客戶資料已更新')
}
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="customer">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'customers' }">客戶清單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ customer.customerCode }}</span>
        </nav>
        <h1>
          {{ customer.name }}
          <StatusTag map="master" :code="customer.status" />
        </h1>
        <!-- 狀態提示用一行彩色字，不用底色框；退回意見目前沒有提供給建立者的 API，先請使用者洽核准主管 -->
        <p v-if="customer.status === 'RETURNED'" class="notice danger" role="alert">
          <AppIcon
            name="ret"
            :size="15"
          />主管已退回，請修改後重新送審。退回原因請洽核准的業務主管。
        </p>
        <p v-else-if="statusNotice" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
      </header>

      <section class="card info" aria-labelledby="info-title">
        <div class="info-head">
          <div class="title-group">
            <h2 id="info-title" class="section-title">基本資料</h2>
          </div>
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
              v-if="actions.edit"
              type="button"
              class="btn"
              @click="formDialog.openEdit(customer)"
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
                  customer.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <!-- 排法和新增／編輯視窗一樣，欄位位置固定 -->
        <dl class="facts">
          <div class="full">
            <dt>名稱</dt>
            <dd>{{ customer.name }}</dd>
          </div>
          <div>
            <dt>統一編號</dt>
            <dd class="mono">{{ customer.taxId || '—' }}</dd>
          </div>
          <div>
            <dt>付款條件</dt>
            <dd>
              {{ paymentTermLabel(customer.paymentTerm) }}
              <button
                v-if="actions.paymentTerm"
                type="button"
                class="link-btn"
                @click="open('paymentTerm')"
              >
                修改<span class="sr-only">付款條件</span>
              </button>
            </dd>
          </div>
          <div>
            <dt>聯絡人</dt>
            <dd>{{ customer.contactName || '—' }}</dd>
          </div>
          <div>
            <dt>電話</dt>
            <dd class="mono">{{ customer.phone || '—' }}</dd>
          </div>
          <div class="full">
            <dt>Email</dt>
            <dd class="mono">{{ customer.email || '—' }}</dd>
          </div>
          <div class="full">
            <dt>地址</dt>
            <dd>{{ customer.address || '—' }}</dd>
          </div>
          <div>
            <dt>建立日期</dt>
            <dd class="mono">{{ formatDate(customer.createdAt) }}</dd>
          </div>
          <div>
            <dt>最後更新</dt>
            <dd class="mono">{{ formatDate(customer.updatedAt) }}</dd>
          </div>
        </dl>
      </section>

      <CustomerItemsSection v-if="canViewItems" :customer-id="customer.id" />
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
  </div>

  <CustomerFormDialog ref="formDialog" @saved="handleSaved" />

  <CustomerReasonDialogs
    v-model:open-dialog="openDialog"
    v-model:payment-term="paymentTerm"
    :customer="customer"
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

.notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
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

.info {
  padding: 20px 24px 22px;
}

.info-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--line-soft);
}

.section-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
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

.title-group {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 14px;
}

.head-note {
  font-size: 12.5px;
  color: var(--ink-3);
}

/* 跟新增／編輯視窗一樣的兩欄表單排法；太寬時不再拉長，避免左右離太遠 */
.facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  max-width: 760px;
  gap: 18px 40px;
  margin: 18px 0 0;
}

.facts .full {
  grid-column: 1 / -1;
}

.facts dt {
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--ink-3);
}

.facts dd {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
  overflow-wrap: anywhere;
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

@media (max-width: 640px) {
  .facts {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
