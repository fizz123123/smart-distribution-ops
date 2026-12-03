<script setup>
import { computed } from 'vue'

import { fetchApprovalHistory } from '@/api/approvals'
import AppIcon from '@/components/AppIcon.vue'
import { useAsync } from '@/composables/useAsync'
import { actionLabel } from '@/config/approvals'
import { formatDateTime } from '@/utils/format'

// 詳情頁標題下的「已退回」提示：附上最新一次的退回原因、退回人與時間。
// 原因來自核准紀錄（GET /approval-requests/history），看得到這筆資料的人都能讀，建立者也看得到。
// 父元件只在狀態為已退回時放這個提示。
const props = defineProps({
  targetType: { type: String, required: true }, // 後端 ApprovalTargetType，例如 CUSTOMER
  targetId: { type: Number, required: true },
  message: { type: String, default: '主管已退回，請修改後重新送審。' },
})

const { data } = useAsync(() => fetchApprovalHistory(props.targetType, props.targetId))

// 最後一筆動作是退回才算數；讀不到時只顯示第一行
const lastReturn = computed(() => {
  const last = data.value?.entries.at(-1)
  return last?.actionType === 'RETURN' ? last : null
})
</script>

<template>
  <div class="return-notice" role="alert">
    <p class="line"><AppIcon name="ret" :size="15" />{{ message }}</p>
    <p v-if="lastReturn" class="reason">
      <span class="who">
        {{ actionLabel('RETURN', targetType) }}原因（{{ lastReturn.actor?.name ?? '—' }}
        <span class="mono">{{ formatDateTime(lastReturn.createdAt) }}</span
        >）：
      </span>
      <span class="comment">{{ lastReturn.comment }}</span>
    </p>
  </div>
</template>

<style scoped>
.return-notice {
  margin-top: 6px;
  font-size: 13.5px;
  color: var(--danger);
}

.line {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
}

.line .icon {
  flex: none;
}

/* 原因縮排對齊第一行的文字 */
.reason {
  margin-top: 2px;
  padding-left: 21px;
  line-height: 1.6;
  color: var(--ink);
  overflow-wrap: anywhere;
}

.comment {
  white-space: pre-line;
}

.who {
  color: var(--danger);
}
</style>
