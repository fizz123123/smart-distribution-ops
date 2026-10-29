<script setup>
import { ref, watch } from 'vue'

// 核准確認對話框：意見選填（後端 ApproveRequest.comment 最多 500 字）。
// 只負責畫面；送出後由父元件呼叫 API，成功再關閉。
const open = defineModel('open', { type: Boolean, required: true })

defineProps({
  targetLabel: { type: String, default: '' },
  isSubmitting: { type: Boolean, default: false },
  error: { type: Object, default: null },
})

const emit = defineEmits(['confirm'])

const comment = ref('')

// 每次打開都清空，避免帶到上一次的意見
watch(open, (isOpen) => {
  if (isOpen) comment.value = ''
})
</script>

<template>
  <el-dialog
    v-model="open"
    title="核准申請"
    width="480px"
    :close-on-click-modal="!isSubmitting"
    :close-on-press-escape="!isSubmitting"
    :show-close="!isSubmitting"
    append-to-body
  >
    <p class="desc">核准「{{ targetLabel }}」後，資料會立即生效。</p>
    <el-form label-position="top" @submit.prevent="emit('confirm', comment.trim())">
      <el-form-item for="approve-comment">
        <template #label>意見<span class="opt">選填</span></template>
        <el-input
          id="approve-comment"
          v-model="comment"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          placeholder="例如 資料確認無誤"
        />
      </el-form-item>
    </el-form>
    <p v-if="error" class="error" role="alert">{{ error.message }}</p>

    <template #footer>
      <el-button :disabled="isSubmitting" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="isSubmitting" @click="emit('confirm', comment.trim())">
        確認核准
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.desc {
  margin-bottom: 14px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink-2);
}

.opt {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 400;
  color: var(--ink-3);
}

.error {
  padding: 10px 12px;
  border-radius: var(--r-md);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: 13px;
  font-weight: 600;
}
</style>
