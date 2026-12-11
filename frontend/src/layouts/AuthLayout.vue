<script setup>
import illustration from '@/assets/login-illustration.webp'

// 不用登入的頁面外框（登入、設定密碼）：左側插圖，右側上方是系統介紹、下方放各頁的表單。
// 插圖裡已經有英文名稱，寬螢幕不再放 Logo；窄螢幕放不下圖，改顯示 Logo。
</script>

<template>
  <div class="blobs" aria-hidden="true"><i class="b1"></i><i class="b2"></i><i class="b3"></i></div>

  <main class="auth-page">
    <div class="frame">
      <section class="brand">
        <img
          class="illustration"
          :src="illustration"
          width="993"
          height="1273"
          alt="THERMAL ROLL 智慧營運系統"
        />
      </section>

      <div class="panel">
        <section class="intro" aria-label="系統介紹">
          <div class="logo" aria-hidden="true">
            <span class="logo-mark mono">TR</span>
            <span>THERMAL<em>ROLL</em></span>
          </div>
          <p class="headline">智慧營運系統</p>
          <p class="lead">整合客戶、訂單、採購、庫存、出貨與應收，營運資訊一目了然。</p>
        </section>

        <slot />
      </div>
    </div>
  </main>

  <footer class="foot mono">THERMAL ROLL</footer>
</template>

<style scoped>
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
  left: -220px;
  top: -240px;
  background: var(--brand-teal);
  opacity: 0.42;
}

.b2 {
  width: 720px;
  height: 720px;
  right: -200px;
  bottom: -240px;
  background: var(--brand-ocean);
  opacity: 0.3;
}

.b3 {
  width: 420px;
  height: 420px;
  left: 40%;
  top: 30%;
  background: var(--brand-sage);
  opacity: 0.3;
}

.auth-page {
  position: relative;
  z-index: 1;
  min-height: calc(100vh - 48px);
  display: grid;
  align-items: center;
  max-width: 1340px;
  margin: 0 auto;
  padding: 40px 32px 24px;
}

/* 左側品牌區 */
.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 800;
  letter-spacing: 0.4px;
  color: var(--ink);
}

.logo em {
  font-style: normal;
  color: var(--accent);
  margin-left: 6px;
}

.logo-mark {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: var(--r-sm);
  background: var(--accent-strong);
  color: #fff;
  font-size: 13px;
  font-weight: 700;
}

.headline {
  font-size: 28px;
  line-height: 1.3;
  font-weight: 800;
  color: var(--accent-strong);
}

.lead {
  margin-top: 6px;
  font-size: 14px;
  line-height: 1.7;
  color: var(--ink-2);
}

/* 插圖：高度跟著視窗，完整顯示不用捲動；背景透明 */
.illustration {
  display: block;
  width: auto;
  max-width: 100%;
  height: auto;
  max-height: min(calc(100vh - 208px), 670px);
  margin: 0 auto;
}

.foot {
  position: relative;
  z-index: 1;
  text-align: center;
  font-size: 11px;
  color: var(--ink-3);
  padding-bottom: 16px;
}

@media (max-width: 900px) {
  .auth-page {
    padding: 32px 16px;
  }

  .panel {
    display: grid;
    gap: 24px;
  }

  .headline {
    margin-top: 20px;
  }

  .brand {
    display: none;
  }
}

/* 寬螢幕：插圖和表單包在同一個框裡，中間用灰線隔開 */
@media (min-width: 901px) {
  .logo {
    display: none;
  }

  .frame {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 540px;
    overflow: hidden;
    border: 1px solid var(--card-edge);
    border-radius: var(--r-xl);
    background: var(--card);
    box-shadow: var(--shadow-card);
  }

  .brand {
    display: grid;
    place-items: center;
    padding: 36px 40px;
  }

  .panel {
    display: flex;
    flex-direction: column;
    justify-content: center;
    border-left: 1px solid var(--line);
  }

  .intro {
    margin: 0 36px;
    padding: 28px 0 24px;
    border-bottom: 1px solid var(--line);
  }

  /* 表單原本自己是一張卡片；在框裡拿掉它的外框和陰影 */
  .panel > :slotted(.card) {
    padding: 22px 36px 24px;
    border: 0;
    border-radius: 0;
    background: none;
    box-shadow: none;
  }

  /* 上面已經有系統名稱的大標，表單的標題縮小一級 */
  .panel :deep(.card h1) {
    font-size: 20px;
  }
}
</style>
