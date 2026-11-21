<script setup>
import { computed, ref, shallowRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import {
  activateCompanyItem,
  deactivateCompanyItem,
  fetchCompanyItem,
  submitCompanyItem,
  updateInventoryPolicy,
} from '@/api/companyItems'
import { fetchUnits } from '@/api/units'
import AppIcon from '@/components/AppIcon.vue'
import RecordInfo from '@/components/RecordInfo.vue'
import StatusTag from '@/components/StatusTag.vue'
import CompanyItemFormDialog from '@/components/companyItems/CompanyItemFormDialog.vue'
import CompanyItemMappingsSection from '@/components/companyItems/CompanyItemMappingsSection.vue'
import CompanyItemReasonDialogs from '@/components/companyItems/CompanyItemReasonDialogs.vue'
import { useAsync } from '@/composables/useAsync'
import {
  companyItemActions,
  formatFactor,
  preferredSupplierText,
  unitLabel,
} from '@/config/companyItems'
import { useAuthStore } from '@/stores/auth'
import { notify } from '@/utils/notify'

// 商品詳情（MDM-02）：基本資料、目前庫存與安全庫存、單位換算、客戶料號對應。
// 依「狀態＋權限」決定可用操作，規則和清單的「⋯」選單共用 companyItemActions。
// 目前庫存先固定顯示 0，M03 接上庫存查詢後再顯示實際數量。
const route = useRoute()
const authStore = useAuthStore()
const itemId = computed(() => Number(route.params.id))

const { data: item, isLoading, error, reload } = useAsync(() => fetchCompanyItem(itemId.value))
const { data: units } = useAsync(fetchUnits)

const actions = computed(() => companyItemActions(item.value, authStore))
const canViewMappings = computed(() => authStore.hasPermission('CUSTOMER_ITEM_MAPPING_VIEW'))

const formDialog = ref(null)

const baseUnitText = computed(() => unitLabel(units.value, item.value?.baseUnit))
const conversions = computed(() => (item.value?.unitConversions ?? []).filter((c) => !c.baseUnit))

const statusNotice = computed(() => {
  switch (item.value?.status) {
    case 'DRAFT':
      return '這是草稿，資料確認後請送審。'
    case 'PENDING_APPROVAL':
      return '等待採購主管核准。核准前不能修改，核准後才能在訂單與採購單中使用。'
    case 'INACTIVE':
      return '已停用：新的訂單與採購單不能選用這項商品，舊單據與歷史資料都保留。'
    default:
      return ''
  }
})

// 對話框與命令
const openDialog = ref('') // deactivate、activate、safetyStock
const safetyStockQty = ref(0)
const isSubmitting = ref(false)
const commandError = shallowRef(null)

function open(name) {
  commandError.value = null
  if (name === 'safetyStock') {
    safetyStockQty.value = Number(item.value.inventoryPolicy?.safetyStockBaseQty ?? 0)
  }
  openDialog.value = name
}

// update：把後端回傳的資料放回畫面（安全庫存回傳的是政策，不是整個商品）
async function run(command, message, update = (updated) => (item.value = updated)) {
  isSubmitting.value = true
  commandError.value = null
  try {
    update(await command())
    openDialog.value = ''
    notify.success(message)
  } catch (e) {
    commandError.value = e
  } finally {
    isSubmitting.value = false
  }
}

const version = () => item.value.version

async function handleSubmit() {
  await run(
    () => submitCompanyItem(itemId.value, { version: version() }),
    `${item.value.itemCode} 已送審，等待採購主管核准`,
  )
  if (commandError.value) notify.error(commandError.value.message)
}

function handleConfirm(name, reason) {
  if (name === 'deactivate') {
    run(() => deactivateCompanyItem(itemId.value, { reason, version: version() }), '商品已停用')
  } else if (name === 'activate') {
    run(() => activateCompanyItem(itemId.value, { reason, version: version() }), '商品已重新啟用')
  } else if (name === 'safetyStock') {
    run(
      () =>
        updateInventoryPolicy(itemId.value, {
          safetyStockBaseQty: safetyStockQty.value,
          reason,
          // 安全庫存政策有自己的版本，和商品的版本分開
          version: item.value.inventoryPolicy?.version ?? 0,
        }),
      '安全庫存已更新',
      (policy) => (item.value = { ...item.value, inventoryPolicy: policy }),
    )
  }
}

function handleSaved(saved, { conversionFailure } = {}) {
  item.value = saved
  if (conversionFailure) {
    notify.error(`基本資料已更新，但單位換算沒有存成功：${conversionFailure.message}`)
  } else {
    notify.success('商品資料已更新')
  }
}

// 一個［編輯］：依狀態與權限決定視窗裡哪些欄位能改
function openEdit() {
  formDialog.value.openEdit(item.value, {
    basic: actions.value.edit,
    conversions: actions.value.editConversions,
    supplier: actions.value.editSupplier,
  })
}
</script>

<template>
  <div class="page">
    <p v-if="error" class="card state error" role="alert">
      {{ error.message }}
      <button type="button" class="btn" @click="reload">重新載入</button>
    </p>

    <template v-else-if="item">
      <header class="page-head">
        <nav class="crumb" aria-label="頁面位置">
          <RouterLink :to="{ name: 'companyItems' }">商品清單</RouterLink>
          <span aria-hidden="true">›</span>
          <span class="mono" aria-current="page">{{ item.itemCode }}</span>
        </nav>
        <h1>
          {{ item.name }}
          <span class="mono code">{{ item.itemCode }}</span>
          <StatusTag map="master" :code="item.status" />
        </h1>
        <!-- 狀態提示用一行彩色字，不用底色框；退回意見目前沒有提供給建立者的 API，先請使用者洽核准主管 -->
        <p v-if="item.status === 'RETURNED'" class="notice danger" role="alert">
          <AppIcon
            name="ret"
            :size="15"
          />主管已退回，請修改後重新送審。退回原因請洽核准的採購主管。
        </p>
        <p v-else-if="statusNotice" class="notice" role="status">
          <AppIcon name="info" :size="15" />{{ statusNotice }}
        </p>
      </header>

      <section class="card info" aria-label="商品資料">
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
              v-if="actions.edit || actions.editConversions"
              type="button"
              class="btn"
              @click="openEdit"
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
                  item.status === 'RETURNED' ? '重新送審' : '送審'
                }}
              </span>
            </button>
          </div>
        </div>

        <!-- 排法同客戶詳情：基本資料、庫存左右並排，窄螢幕改上下排 -->
        <div class="groups">
          <section class="group" aria-labelledby="basic-title">
            <h3 id="basic-title" class="group-title">基本資料</h3>
            <dl class="pairs">
              <div>
                <dt>公司料號</dt>
                <dd class="mono">{{ item.itemCode }}</dd>
              </div>
              <div>
                <dt>品名</dt>
                <dd>{{ item.name }}</dd>
              </div>
              <div>
                <dt>庫存基準單位</dt>
                <dd>{{ baseUnitText }}</dd>
              </div>
              <div>
                <dt>單位換算</dt>
                <dd>
                  <template v-if="conversions.length">
                    <span v-for="(c, i) in conversions" :key="c.unit">
                      <template v-if="i">、</template>1 {{ unitLabel(units, c.unit) }}＝{{
                        formatFactor(c.factor)
                      }}
                      {{ baseUnitText }}
                    </span>
                  </template>
                  <span v-else class="muted">尚未設定</span>
                </dd>
              </div>
              <div>
                <dt>偏好供應商</dt>
                <dd>{{ preferredSupplierText(item) }}</dd>
              </div>
            </dl>
          </section>
          <section class="group" aria-labelledby="stock-title">
            <h3 id="stock-title" class="group-title">庫存</h3>
            <dl class="pairs">
              <div>
                <dt>安全庫存</dt>
                <dd class="nums">
                  {{ formatFactor(item.inventoryPolicy?.safetyStockBaseQty ?? 0) }}
                  {{ baseUnitText }}
                  <button
                    v-if="actions.safetyStock"
                    type="button"
                    class="link-btn"
                    @click="open('safetyStock')"
                  >
                    修改<span class="sr-only">安全庫存</span>
                  </button>
                </dd>
              </div>
              <!-- 現有、已預留、可用先固定顯示 0，M03 接上庫存查詢後再顯示實際數量 -->
              <div>
                <dt>現有</dt>
                <dd class="nums">0 {{ baseUnitText }}</dd>
              </div>
              <div>
                <dt>已預留</dt>
                <dd class="nums">0 {{ baseUnitText }}</dd>
              </div>
              <div>
                <dt>可用</dt>
                <dd class="nums">0 {{ baseUnitText }}</dd>
              </div>
            </dl>
          </section>
        </div>

        <dl class="record-line">
          <RecordInfo :created-at="item.createdAt" :updated-at="item.updatedAt" />
        </dl>
      </section>

      <CompanyItemMappingsSection
        v-if="canViewMappings"
        :item-id="item.id"
        :item-code="item.itemCode"
      />
    </template>

    <p v-else-if="isLoading" class="card state">載入中…</p>
  </div>

  <CompanyItemFormDialog ref="formDialog" :units="units ?? []" @saved="handleSaved" />

  <CompanyItemReasonDialogs
    v-model:open-dialog="openDialog"
    :units="units ?? []"
    v-model:safety-stock-qty="safetyStockQty"
    :item="item"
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

.page-head h1 .code {
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-3);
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

/* 基本資料：同客戶詳情，兩組左右並排、欄位名在左 */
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

/* 數量用等寬數字對齊 */
.nums {
  font-variant-numeric: tabular-nums;
}

.muted {
  color: var(--ink-3);
}

.record-line {
  margin: 12px 0 0;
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
