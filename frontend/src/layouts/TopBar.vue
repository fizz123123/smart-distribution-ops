<script setup>
import AppIcon from '@/components/AppIcon.vue'
import AccountMenu from './AccountMenu.vue'
import GlobalSearch from './GlobalSearch.vue'
import NotificationBell from './NotificationBell.vue'
import { useAppStore } from '@/stores/app'
import { formatTime } from '@/utils/format'

const appStore = useAppStore()
</script>

<template>
  <header class="bar">
    <div class="tools">
      <GlobalSearch />
      <!-- 更新時間放在提示文字裡；工作台另外顯示在問候語後面 -->
      <button
        class="icon-btn"
        type="button"
        :aria-label="`重新整理（資料更新於 ${formatTime(appStore.lastSyncedAt)}）`"
        :title="`重新整理・資料更新於 ${formatTime(appStore.lastSyncedAt)}`"
        @click="appStore.requestRefresh"
      >
        <AppIcon name="refresh" />
      </button>
      <!-- 通知：目前只有被退回、被駁回，由前端查各清單整理 -->
      <NotificationBell />
    </div>

    <div class="account-cell">
      <AccountMenu />
    </div>
  </header>
</template>

<style scoped>
.bar {
  position: relative;
  z-index: 30;
  display: flex;
  align-items: center;
  height: var(--bar-h);
}

.tools {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-right: 12px;
}

/* 頭像前一條細分隔線，跟工具圖示分開 */
.account-cell {
  display: flex;
  align-items: center;
  height: 32px;
  padding-left: 14px;
  border-left: 1px solid var(--line);
}
</style>
