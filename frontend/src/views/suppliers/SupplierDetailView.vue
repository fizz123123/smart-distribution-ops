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
import RecordInfo from '@/components/RecordInfo.vue'
import StatusTag from '@/components/StatusTag.vue'
import ApprovalHistorySection from '@/components/approvals/ApprovalHistorySection.vue'
import ApprovalReturnNotice from '@/components/approvals/ApprovalReturnNotice.vue'
import ApprovalReviewCard from '@/components/approvals/ApprovalReviewCard.vue'
import SupplierFormDialog from '@/components/suppliers/SupplierFormDialog.vue'
import SupplierReasonDialogs from '@/components/suppliers/SupplierReasonDialogs.vue'
import { useAsync } from '@/composables/useAsync'
import { supplierActions } from '@/config/suppliers'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 供應商詳情（MDM-04）：基本資料與操作按鈕；待核准時採購主管在這頁核准，下方是核准紀錄。
// 依「狀態＋權限」決定可用操作，規則和清單每一列的操作按鈕共用 supplierActions。
const route = useRoute()
const authStore = useAuthStore()
const supplierId = computed(() => Number(route.params.id))

const { data: supplier, isLoading, error, reload } = useAsync(() => fetchSupplier(supplierId.value))
const historySection = ref(null)

const actions = computed(() => supplierActions(supplier.value, authStore))

const formDialog = ref(null)

const statusNotice = computed(() => {
  switch (supplier.value?.status) {
    case 'DRAFT':
      return '此為草稿，確認資料後請送審。'
    case 'PENDING_APPROVAL':
      return '等待採購主管核准。核准前無法修改，核准後即可在採購單中選用。'
    case 'INACTIVE':
      return '已停用：新採購單無法選用此供應商，既有採購單與歷史資料均保留。'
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
  else historySection.value?.reload()
}

// 核准或退回後：重新載入資料與核准紀錄
function handleDecided() {
  reload()
  historySection.value?.reload()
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
          <RouterLink :to="{ name: 'suppliers' }">供應商名單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ supplier.supplierCode }}</span>
        </nav>
        <h1>
          {{ supplier.name }}
          <StatusTag map="master" :code="supplier.status" />
        </h1>
        <!-- 狀態提示用一行彩色字，不用底色框；退回時附上核准紀錄裡最新的退回原因 -->
        <ApprovalReturnNotice
          v-if="supplier.status === 'RETURNED'"
          target-type="SUPPLIER"
          :target-id="supplier.id"
        />
        <!-- 主管看得到下面的待核准卡片，就不再顯示「等待核准」提示 -->
        <p v-else-if="statusNotice && !actions.review" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
      </header>

      <ApprovalReviewCard
        v-if="actions.review"
        target-type="SUPPLIER"
        :target-id="supplier.id"
        :target-label="supplier.name"
        @decided="handleDecided"
      />

      <section class="card info" aria-label="供應商資料">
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

        <!-- 基本資料、聯絡資訊左右並排，窄螢幕改上下排（同客戶詳情） -->
        <div class="groups">
          <section class="group" aria-labelledby="basic-title">
            <h3 id="basic-title" class="group-title">基本資料</h3>
            <dl class="pairs">
              <div>
                <dt>供應商編號</dt>
                <dd class="mono">{{ supplier.supplierCode }}</dd>
              </div>
              <div>
                <dt>供應商名稱</dt>
                <dd>{{ supplier.name }}</dd>
              </div>
              <div>
                <dt>統一編號</dt>
                <dd class="nums">{{ supplier.taxId || '—' }}</dd>
              </div>
            </dl>
          </section>
          <section class="group" aria-labelledby="contact-title">
            <h3 id="contact-title" class="group-title">聯絡資訊</h3>
            <dl class="pairs">
              <div>
                <dt>聯絡人</dt>
                <dd>{{ supplier.contactName || '—' }}</dd>
              </div>
              <div>
                <dt>電話</dt>
                <dd class="nums">
                  <a v-if="supplier.phone" :href="`tel:${supplier.phone}`" class="detail-link">{{
                    supplier.phone
                  }}</a>
                  <template v-else>—</template>
                </dd>
              </div>
              <div>
                <dt>Email</dt>
                <dd>
                  <a v-if="supplier.email" :href="`mailto:${supplier.email}`" class="detail-link">{{
                    supplier.email
                  }}</a>
                  <template v-else>—</template>
                </dd>
              </div>
              <div>
                <dt>地址</dt>
                <dd>{{ supplier.address || '—' }}</dd>
              </div>
            </dl>
          </section>
        </div>

        <dl class="record-line">
          <RecordInfo :created-at="supplier.createdAt" :updated-at="supplier.updatedAt" />
        </dl>
      </section>

      <section class="card detail-tabs" aria-label="核准紀錄">
        <el-tabs model-value="history">
          <el-tab-pane label="核准紀錄" name="history">
            <div class="history-pane">
              <ApprovalHistorySection
                ref="historySection"
                accordion
                target-type="SUPPLIER"
                :target-id="supplier.id"
                :created-at="supplier.createdAt"
              />
            </div>
          </el-tab-pane>
        </el-tabs>
      </section>
    </template>

    <p v-else-if="isLoading" class="card state page-placeholder">
      <span class="loading-hint">載入中…</span>
    </p>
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

/* 一般字體搭配等寬數字：電話、統編的數字對齊，但不像代碼那麼硬 */
.nums {
  font-variant-numeric: tabular-nums;
}

.record-line {
  margin: 12px 0 0;
}

.detail-link {
  font-weight: 500;
  color: var(--accent);
  text-decoration: none;
}

.detail-link:hover {
  text-decoration: underline;
}

/* 分頁籤卡片：分頁籤列貼齊卡片上緣，核准紀錄是風琴式（一輪一列，點開看經過與意見） */
.detail-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 20px;
}

.history-pane {
  padding: 14px 20px 10px;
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
