<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { createCustomerPrice } from '@/api/customerPrices'
import AppIcon from '@/components/AppIcon.vue'
import { pricingUnitOptions } from '@/config/customerItemMappings'
import { todayDate } from '@/utils/format'

// 新增價格對話框（MDM-03）。父元件用 ref 呼叫 openCreate()，新增成功後收到 saved 事件。
// 價格沒有草稿：新增後直接送業務主管覆核，核准後在生效日取代同單位的舊價格。
// 生效日不填＝核准當日生效（可填未來日期預先調價，不能選過去）；截止日不填＝不限期（後端 CreateCustomerPriceRequest）。
const props = defineProps({
  mapping: { type: Object, default: null }, // 客戶料號詳情
  item: { type: Object, default: null }, // 公司料號詳情（含單位換算）
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name }]
})

const emit = defineEmits(['saved'])

const isOpen = ref(false)
const formRef = ref(null)
const form = reactive({
  pricingUnit: '',
  unitPriceExcludingTax: undefined,
  effectiveFrom: '',
  effectiveTo: '',
})
const isSubmitting = ref(false)
const error = shallowRef(null)

const unitOptions = computed(() => pricingUnitOptions(props.item, props.units))

// 日期限制同後端 PricePeriods：價格不溯及既往，生效日不能早於今天；
// 截止日不能早於生效日（沒填生效日時是核准當日，最早就是今天）
const dateText = (date) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
const isBeforeToday = (date) => dateText(date) < todayDate()
const isBeforeEffectiveFrom = (date) => dateText(date) < (form.effectiveFrom || todayDate())
// 生效日改到截止日之後時，清掉截止日請使用者重選
function changeEffectiveFrom() {
  if (form.effectiveFrom && form.effectiveTo && form.effectiveTo < form.effectiveFrom) {
    form.effectiveTo = ''
  }
}

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

// 驗證規則：單價大於 0、最多 2 位小數（後端仍會再驗證一次）
const rules = {
  pricingUnit: [{ required: true, message: '請選擇計價單位', trigger: 'change' }],
  unitPriceExcludingTax: [
    { required: true, message: '請輸入未稅單價', trigger: 'blur' },
    {
      validator: (rule, value, callback) =>
        Number(value) > 0 && (String(value).split('.')[1]?.length ?? 0) <= 2
          ? callback()
          : callback(new Error('單價須大於 0，最多 2 位小數')),
      trigger: 'blur',
    },
  ],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

function openCreate() {
  Object.assign(form, {
    pricingUnit: props.item?.baseUnit ?? '',
    unitPriceExcludingTax: undefined,
    effectiveFrom: '',
    effectiveTo: '',
  })
  error.value = null
  isOpen.value = true
}

async function save() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return
  isSubmitting.value = true
  error.value = null
  try {
    const saved = await createCustomerPrice({
      customerItemMappingId: props.mapping.id,
      pricingUnit: form.pricingUnit,
      unitPriceExcludingTax: Number(form.unitPriceExcludingTax),
      effectiveFrom: form.effectiveFrom || null,
      effectiveTo: form.effectiveTo || null,
    })
    isOpen.value = false
    emit('saved', saved)
  } catch (e) {
    error.value = e
  } finally {
    isSubmitting.value = false
  }
}

defineExpose({ openCreate })
</script>

<template>
  <el-dialog
    v-model="open"
    width="520px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        新增價格
        <span v-if="mapping" class="mono code">{{ mapping.customerItemCode }}</span>
      </h2>
      <p class="lead">新增後將直接送交業務主管覆核；核准後自生效日起取代同一計價單位的現行價格。</p>
    </template>

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      :disabled="isSubmitting"
      @submit.prevent="save"
    >
      <el-form-item
        label="計價單位"
        prop="pricingUnit"
        for="price-unit"
        :error="fieldErrorOf('pricingUnit')"
      >
        <el-select id="price-unit" v-model="form.pricingUnit" style="width: 100%">
          <el-option v-for="o in unitOptions" :key="o.value" :label="o.label" :value="o.value">
            <span>{{ o.label }}</span>
            <span class="option-hint">{{ o.hint }}</span>
          </el-option>
        </el-select>
        <div class="help">僅能選擇此商品的庫存基準單位，或已設定換算的單位。</div>
      </el-form-item>

      <el-form-item
        label="未稅單價（新臺幣）"
        prop="unitPriceExcludingTax"
        for="price-amount"
        :error="fieldErrorOf('unitPriceExcludingTax')"
      >
        <el-input-number
          id="price-amount"
          v-model="form.unitPriceExcludingTax"
          :min="0"
          :controls="false"
          placeholder="例如：118"
          style="width: 100%"
        />
      </el-form-item>

      <!-- 生效日、截止日左右並排，窄螢幕改上下排 -->
      <div class="date-row">
        <el-form-item for="price-from" :error="fieldErrorOf('effectiveFrom')">
          <template #label>生效日<span class="opt">選填</span></template>
          <el-date-picker
            id="price-from"
            v-model="form.effectiveFrom"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="核准當日"
            :disabled-date="isBeforeToday"
            style="width: 100%"
            @change="changeEffectiveFrom"
          />
          <div class="help">未指定時，自核准當日起生效。</div>
        </el-form-item>

        <el-form-item for="price-to" :error="fieldErrorOf('effectiveTo')">
          <template #label>截止日<span class="opt">選填</span></template>
          <el-date-picker
            id="price-to"
            v-model="form.effectiveTo"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="不限期"
            :disabled-date="isBeforeEffectiveFrom"
            style="width: 100%"
          />
          <div class="help">未指定時，持續有效至下一個價格生效。</div>
        </el-form-item>
      </div>
    </el-form>

    <p class="note" role="note">
      <AppIcon name="info" :size="16" />
      <span>同一計價單位若已有價格待覆核，須待主管覆核完成後才能再新增。</span>
    </p>

    <p v-if="error && !error.fieldErrors?.length" class="error" role="alert">
      {{ error.message }}
    </p>

    <template #footer>
      <el-button text :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="save">新增並送覆核</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.title {
  font-size: 20px;
  font-weight: 800;
  color: var(--accent-strong);
}

.code {
  margin-left: 10px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-3);
}

.lead {
  margin-top: 6px;
  font-size: 13px;
  color: var(--ink-3);
}

.date-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

@media (max-width: 640px) {
  .date-row {
    grid-template-columns: minmax(0, 1fr);
  }
}

.opt {
  margin-left: 6px;
  font-size: 13px;
  font-weight: 400;
  color: var(--ink-3);
}

.option-hint {
  float: right;
  margin-left: 16px;
  font-size: 12px;
  color: var(--ink-3);
}

.help {
  width: 100%;
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.4;
  color: var(--ink-3);
}

.note {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  margin-top: 4px;
  padding: 12px 14px;
  border-radius: var(--r-lg);
  background: rgba(105, 176, 172, 0.14);
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--ink-2);
}

.note .icon {
  flex: none;
  margin-top: 2px;
}

.error {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 13px;
  font-weight: 600;
}
</style>
