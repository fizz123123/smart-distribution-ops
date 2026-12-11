<script setup>
import TopBar from './TopBar.vue'
import SideNav from './SideNav.vue'
import { useSidebar } from '@/composables/useSidebar'
import { useAppStore } from '@/stores/app'

const appStore = useAppStore()
const { isCollapsed } = useSidebar()
</script>

<template>
  <div class="blobs" aria-hidden="true">
    <i class="b1"></i><i class="b2"></i><i class="b3"></i><i class="b4"></i>
  </div>

  <a class="skip" href="#main">跳至主要內容</a>

  <!-- 兩區版面：左側（Logo＋選單＋狀態），右側（工作區）。
       右上角工具不再是一整條頂部列，而是疊在工作區右上角，和頁面標題同一排。 -->
  <div class="app" :class="{ 'side-collapsed': isCollapsed }">
    <SideNav class="area-side" />
    <TopBar class="area-bar" />
    <main id="main" class="area-main" tabindex="-1">
      <!-- refreshKey 改變時重新掛載頁面，頁面會重新呼叫自己的 API -->
      <RouterView :key="appStore.refreshKey" />
    </main>
  </div>
</template>

<style scoped>
/* 背景光暈：濃度調淡（約原本的一半），只留隱約的藍綠色調，不和內容搶注意力 */
.blobs i {
  position: fixed;
  border-radius: 50%;
  filter: blur(90px);
  z-index: 0;
  pointer-events: none;
}

.b1 {
  width: 760px;
  height: 760px;
  left: -240px;
  top: -260px;
  background: var(--brand-teal);
  opacity: 0.18;
}

.b2 {
  width: 780px;
  height: 780px;
  right: -260px;
  top: 180px;
  background: var(--brand-ocean);
  opacity: 0.12;
}

.b3 {
  width: 600px;
  height: 600px;
  left: 40%;
  bottom: -320px;
  background: var(--brand-cyan);
  opacity: 0.1;
}

.b4 {
  width: 420px;
  height: 420px;
  left: 28%;
  top: -120px;
  background: var(--brand-sage);
  opacity: 0.12;
}

.skip {
  position: absolute;
  left: 16px;
  top: -60px;
  z-index: 100;
  padding: 8px 14px;
  border-radius: var(--r-md);
  background: var(--accent-strong);
  color: #fff;
}

.skip:focus {
  top: 16px;
}

.app {
  --current-side-w: var(--side-w);
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: var(--current-side-w) minmax(0, 1fr);
  grid-template-areas: 'side main';
  gap: var(--gap);
  min-height: calc(100vh - 28px);
  margin: 14px;
  transition: grid-template-columns 0.2s ease;
}

.app.side-collapsed {
  --current-side-w: var(--side-w-collapsed);
}

.area-bar {
  grid-area: main;
  align-self: start;
  justify-self: end;
  position: relative;
  z-index: 30;
}

.area-side {
  grid-area: side;
  align-self: start;
  position: sticky;
  top: 14px;
  z-index: 40;
  height: calc(100vh - 28px);
}

.area-main {
  grid-area: main;
  min-width: 0;
}

.area-main:focus {
  outline: none;
}

/* 標題列的背景裝飾：一條水管從標題右邊延伸到右上角工具的前面，貼著卡片上緣。
   放在內容的最底層（z-index -1），被卡片蓋住的部分不會露出來；左端淡出，不和標題重疊。
   標題列放不下的寬度（視窗窄）從左邊開始截掉，再窄就不顯示 */
@media (min-width: 901px) {
  .area-main {
    position: relative;
    isolation: isolate;
  }

  .area-main::before {
    content: '';
    position: absolute;
    z-index: -1;
    top: -14px;
    right: 155px;
    width: min(752px, calc(100% - 155px - 220px));
    height: 88px;
    background: url('@/assets/page-decoration.webp') no-repeat right top / 752px auto;
    mask-image: linear-gradient(to right, transparent, #000 25%);
    pointer-events: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .app {
    transition: none;
  }
}

@media (max-width: 900px) {
  .app {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: auto auto 1fr;
    grid-template-areas: 'bar' 'side' 'main';
    --tools-w: 0px;
  }

  .area-bar {
    grid-area: bar;
  }

  .area-side {
    position: static;
    height: auto;
  }
}
</style>
