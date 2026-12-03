<script setup>
import { computed, reactive, ref, shallowRef } from 'vue'

import { createStandardPrice } from '@/api/standardPrices'
import AppIcon from '@/components/AppIcon.vue'
import { isValidUnitPrice } from '@/config/companyItems'
import { pricingUnitOptions } from '@/config/customerItemMappings'

// 新增標準售價對話框。父元件用 ref 呼叫 openCreate()，新增成功後收到 saved 事件。
// 價格沒有草稿：新增後直接送業務主管覆核；核准後在生效日取代同單位的舊價格。
const props = defineProps({
  item: { type: Object, default: null }, // 商品詳情（含單位換算）
  units: { type: Array, default: () => [] }, // 單位清單 [{ code, name }]
})

const emit = defineEmits(['saved'])

const emptyForm = () => ({
  pricingUnit: props.item?.baseUnit ?? '',
  unitPriceExcludingTax: undefined,
  effectiveFrom: '',
  effectiveTo: '',
})

const isOpen = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const isSubmitting = ref(false)
const error = shallowRef(null)

const unitOptions = computed(() => pricingUnitOptions(props.item, props.units))

// 送出中不能關閉
const open = computed({
  get: () => isOpen.value,
  set: (value) => {
    if (!value && isSubmitting.value) return
    isOpen.value = value
  },
})

const rules = {
  pricingUnit: [{ required: true, message: '請選擇計價單位', trigger: 'change' }],
  unitPriceExcludingTax: [
    { required: true, message: '請輸入未稅單價', trigger: 'blur' },
    {
      validator: (rule, value, callback) =>
        isValidUnitPrice(value) ? callback() : callback(new Error('單價須大於 0，最多 2 位小數')),
      trigger: 'blur',
    },
  ],
}

// 後端回的 fieldErrors 顯示在對應欄位下方
const fieldErrorOf = (field) =>
  error.value?.fieldErrors?.find((e) => e.field === field)?.message ?? ''

function openCreate() {
  Object.assign(form, emptyForm())
  error.value = null
  isOpen.value = true
}

async function save() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return
  isSubmitting.value = true
  error.value = null
  try {
    const saved = await createStandardPrice({
      companyItemId: props.item.id,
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
    width="560px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <template #header>
      <h2 class="title">
        新增標準售價
        <span v-if="item" class="mono code">{{ item.itemCode }}</span>
      </h2>
      <p class="lead">新增後直接送業務主管覆核，核准後在生效日取代同單位的舊價格。</p>
    </template>

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      :disabled="isSubmitting"
      class="grid"
      @submit.prevent="save"
    >
      <el-form-item
        label="計價單位"
        prop="pricingUnit"
        for="standard-price-unit"
        :error="fieldErrorOf('pricingUnit')"
      >
        <el-select id="standard-price-unit" v-model="form.pricingUnit" style="width: 100%">
          <el-option v-for="o in unitOptions" :key="o.value" :label="o.label" :value="o.value">
            <span>{{ o.label }}</span>
            <span class="option-hint">{{ o.hint }}</span>
          </el-option>
        </el-select>
        <div class="help">只能選庫存基準單位，或已設定換算的單位。</div>
      </el-form-item>

      <el-form-item
        label="未稅單價（新台幣）"
        prop="unitPriceExcludingTax"
        for="standard-price-amount"
        :error="fieldErrorOf('unitPriceExcludingTax')"
      >
        <el-input-number
          id="standard-price-amount"
          v-model="form.unitPriceExcludingTax"
          :min="0"
          :controls="false"
          placeholder="例如 118"
          style="width: 100%"
        />
      </el-form-item>

      <el-form-item for="standard-price-from" :error="fieldErrorOf('effectiveFrom')">
        <template #label>生效日<span class="opt">選填</span></template>
        <el-date-picker
          id="standard-price-from"
          v-model="form.effectiveFrom"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="核准當天"
          style="width: 100%"
        />
        <div class="help">不填就是核准當天生效；可以填未來日期預先排定調價。</div>
      </el-form-item>

      <el-form-item for="standard-price-to" :error="fieldErrorOf('effectiveTo')">
        <template #label>截止日<span class="opt">選填</span></template>
        <el-date-picker
          id="standard-price-to"
          v-model="form.effectiveTo"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="不限期"
          style="width: 100%"
        />
        <div class="help">不填就一直有效，直到下一個價格接手。</div>
      </el-form-item>
    </el-form>

    <p class="note" role="note">
      <AppIcon name="info" :size="16" />
      <span>同一個計價單位已有價格在等待覆核時，要等主管處理完才能再新增。</span>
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

.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.opt {
  margin-left: 6px;
  font-size: 12px;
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
  font-size: 12px;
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

@media (max-width: 640px) {
  .grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
