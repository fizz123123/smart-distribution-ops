<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  activateSupplier,
  deactivateSupplier,
  fetchSupplier,
  submitSupplier,
} from '@/api/suppliers'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import SupplierFormDialog from '@/components/suppliers/SupplierFormDialog.vue'
import SupplierReasonDialogs from '@/components/suppliers/SupplierReasonDialogs.vue'
import { useAsync } from '@/composables/useAsync'
import { supplierActions } from '@/config/suppliers'
import { useAuthStore } from '@/stores/auth'
import { formatDate } from '@/utils/format'
import { notify } from '@/utils/notify'

// 供應商詳情（MDM-04）：基本資料與操作按鈕。採購單在 M04 再加。
// 依「狀態＋權限」決定可用操作，規則和清單的「⋯」選單共用 supplierActions。
const route = useRoute()
const authStore = useAuthStore()
const supplierId = computed(() => Number(route.params.id))

const { data: supplier, isLoading, error, reload } = useAsync(() => fetchSupplier(supplierId.value))

const actions = computed(() => supplierActions(supplier.value, authStore))

const formDialog = ref(null)

const statusNotice = computed(() => {
  switch (supplier.value?.status) {
    case 'DRAFT':
      return '這是草稿，資料確認後請送審。'
    case 'PENDING_APPROVAL':
      return '等待採購主管核准。核准前不能修改，核准後才能在採購單中選用。'
    case 'INACTIVE':
      return '已停用：新採購單不能選用這位供應商，舊採購單與歷史資料都保留。'
    default:
      return ''
  }
})

// 對話框與命令
const openDialog = ref('') // deactivate、activate
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(name) {
  commandError.value = null
  openDialog.value = name
}

async function run(command, message) {
  isSubmitting.value = true
  commandError.value = null
  try {
    supplier.value = await command()
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => supplier.value.version

async function handleSubmit() {
  await run(
    () => submitSupplier(supplierId.value, { version: version() }),
    `${supplier.value.supplierCode} 已送審，等待採購主管核准`,
  )
  if (commandError.value) notify.error(commandError.value.message)
}

function handleConfirm(name, reason) {
  if (name === 'deactivate') {
    run(() => deactivateSupplier(supplierId.value, { reason, version: version() }), '供應商已停用')
  } else if (name === 'activate') {
    run(
      () => activateSupplier(supplierId.value, { reason, version: version() }),
      '供應商已重新啟用',
    )
  }
}

function handleSaved(saved) {
  supplier.value = saved
  notify.success('供應商資料已更新')
}
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="supplier">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'suppliers' }">供應商管理</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ supplier.supplierCode }}</span>
        </nav>
        <h1>
          {{ supplier.name }}
          <StatusTag map="master" :code="supplier.status" />
        </h1>
        <!-- 狀態提示用一行彩色字，不用底色框；退回意見目前沒有提供給建立者的 API，先請使用者洽核准主管 -->
        <p v-if="supplier.status === 'RETURNED'" class="notice danger" role="alert">
          <AppIcon
            name="ret"
            :size="15"
          />主管已退回，請修改後重新送審。退回原因請洽核准的採購主管。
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
              @click="formDialog.openEdit(supplier)"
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
                  supplier.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <!-- 排法和新增／編輯供應商視窗一樣，跟客戶詳情同一套 -->
        <dl class="facts">
          <div class="full">
            <dt>名稱</dt>
            <dd>{{ supplier.name }}</dd>
          </div>
          <div>
            <dt>統一編號</dt>
            <dd class="mono">{{ supplier.taxId || '—' }}</dd>
          </div>
          <div>
            <dt>聯絡人</dt>
            <dd>{{ supplier.contactName || '—' }}</dd>
          </div>
          <div>
            <dt>電話</dt>
            <dd class="mono">{{ supplier.phone || '—' }}</dd>
          </div>
          <div>
            <dt>Email</dt>
            <dd class="mono">{{ supplier.email || '—' }}</dd>
          </div>
          <div class="full">
            <dt>地址</dt>
            <dd>{{ supplier.address || '—' }}</dd>
          </div>
          <div>
            <dt>建立日期</dt>
            <dd class="mono">{{ formatDate(supplier.createdAt) }}</dd>
          </div>
          <div>
            <dt>最後更新</dt>
            <dd class="mono">{{ formatDate(supplier.updatedAt) }}</dd>
          </div>
        </dl>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
  </div>

  <SupplierFormDialog ref="formDialog" @saved="handleSaved" />

  <SupplierReasonDialogs
    v-model:open-dialog="openDialog"
    :supplier="supplier"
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
