<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import {
  askAssistant,
  fetchAssistantConversation,
  fetchAssistantConversations,
  startAssistantConversation,
} from '@/api/assistantConversations'
import AppIcon from '@/components/AppIcon.vue'
import AssistantAnswer from '@/components/assistant/AssistantAnswer.vue'
import AssistantHistory from '@/components/assistant/AssistantHistory.vue'
import AssistantTopics from '@/components/assistant/AssistantTopics.vue'
import { availableAssistantTopics, QUESTION_MAX_LENGTH } from '@/config/assistant'
import { useAuthStore } from '@/stores/auth'

// 營運助理（AI-02）：中間是對話，右邊是對話紀錄；窄螢幕的紀錄改成側邊面板。
// 對話與紀錄都存在後端，只有提問者自己看得到。開啟中的對話記在網址的 ?id=。
// 回答是同步的，送出後顯示「查詢中，請稍候」，等後端回應再顯示回答。
const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

// 查詢主題只列有分析權限的；一個都沒有時不顯示主題，只能直接輸入問題
const topics = computed(() => availableAssistantTopics(authStore.hasPermission))

const activeId = computed(() => Number(route.query.id) || null)

// ---- 對話紀錄 ----
const PAGE_SIZE = 20
const list = ref([])
const page = ref(0)
const totalPages = ref(0)
const total = ref(0)
const isListLoading = ref(true)
const listError = ref('')

async function loadList(n = 0) {
  isListLoading.value = n === 0 && !list.value.length
  listError.value = ''
  try {
    const result = await fetchAssistantConversations({ page: n, size: PAGE_SIZE })
    list.value = n === 0 ? result.content : [...list.value, ...result.content]
    page.value = result.page
    totalPages.value = result.totalPages
    total.value = result.totalElements
  } catch (e) {
    listError.value = e.message
  } finally {
    isListLoading.value = false
  }
}

// ---- 開啟中的對話 ----
const conversation = ref(null)
const isLoading = ref(false)
const loadError = ref('')
const messagePane = ref(null)
const input = ref(null)

// 這段對話所有回答引用過的來源：參考資料把查詢條件裡的編號換成名稱時用
const sources = computed(
  () =>
    new Map(
      (conversation.value?.turns ?? []).flatMap((t) =>
        (t.sourceReferences ?? []).map((s) => [s.refId, s]),
      ),
    ),
)

async function scrollEnd() {
  await nextTick()
  const el = messagePane.value
  if (el) el.scrollTop = el.scrollHeight
}

async function loadConversation(id) {
  isLoading.value = true
  loadError.value = ''
  try {
    const result = await fetchAssistantConversation(id)
    if (activeId.value !== id) return
    conversation.value = result
    isLoading.value = false // 先換掉「載入中」，捲到底時對話內容才已經畫出來
    scrollEnd()
  } catch (e) {
    if (activeId.value === id) loadError.value = e.message
  } finally {
    isLoading.value = false
  }
}

// ---- 提問 ----
const question = ref('')
const pending = ref(null) // 等待回覆中的 { conversationId, question }
const sendError = ref(null) // 送出失敗：{ conversationId, question, message }
const showTopics = ref(false) // 對話中按「查詢主題」時，在對話最後列出主題
const busy = computed(() => Boolean(pending.value))
const isHere = (conversationId) => conversationId === activeId.value

async function ask(value) {
  const text = value.trim().slice(0, QUESTION_MAX_LENGTH)
  if (!text || busy.value) return
  const conversationId = activeId.value
  question.value = ''
  sendError.value = null
  showTopics.value = false
  pending.value = { conversationId, question: text }
  scrollEnd()
  try {
    if (conversationId) {
      const turn = await askAssistant(conversationId, text)
      if (isHere(conversationId) && conversation.value?.id === conversationId) {
        conversation.value.turns.push(turn)
      }
    } else {
      const created = await startAssistantConversation(text)
      if (isHere(null)) {
        conversation.value = created
        router.replace({ query: { ...route.query, id: created.id } })
      }
    }
    loadList(0)
  } catch (e) {
    if (isHere(conversationId))
      sendError.value = { conversationId, question: text, message: e.message }
  } finally {
    pending.value = null
    scrollEnd()
  }
}

function questionKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
    event.preventDefault()
    ask(question.value)
  }
}

function toggleTopics() {
  if (!activeId.value) {
    if (messagePane.value) messagePane.value.scrollTop = 0
    return
  }
  showTopics.value = !showTopics.value
  if (showTopics.value) scrollEnd()
}

// ---- 切換對話 ----
const historyOpen = ref(false)

function selectConversation(id) {
  historyOpen.value = false
  if (id !== activeId.value) router.replace({ query: { ...route.query, id } })
}

async function newConversation() {
  historyOpen.value = false
  const query = { ...route.query }
  delete query.id
  await router.replace({ query })
  input.value?.focus()
}

watch(
  activeId,
  (id) => {
    showTopics.value = false
    sendError.value = null
    loadError.value = ''
    if (!id) {
      conversation.value = null
      return
    }
    // 剛開始的新對話已經有完整內容，不用再查一次
    if (conversation.value?.id === id) return
    conversation.value = null
    loadConversation(id)
  },
  { immediate: true },
)

const pendingHere = computed(() => pending.value && isHere(pending.value.conversationId))
const sendErrorHere = computed(() => sendError.value && isHere(sendError.value.conversationId))
const showWelcome = computed(() => !activeId.value && !pendingHere.value && !sendErrorHere.value)
const todayLabel = new Intl.DateTimeFormat('zh-TW', {
  timeZone: 'Asia/Taipei',
  month: 'long',
  day: 'numeric',
  weekday: 'long',
}).format(new Date())

// ---- 窄螢幕：對話紀錄改成側邊面板 ----
const media = window.matchMedia('(max-width: 1100px)')
const compact = ref(media.matches)
function onMediaChange(event) {
  compact.value = event.matches
  historyOpen.value = false
}

onMounted(() => {
  loadList(0)
  media.addEventListener('change', onMediaChange)
})
onBeforeUnmount(() => media.removeEventListener('change', onMediaChange))
</script>

<template>
  <div class="assistant">
    <header class="page-head">
      <h1>營運助理</h1>
      <button
        v-if="compact"
        type="button"
        class="history-open"
        :aria-expanded="historyOpen"
        @click="historyOpen = true"
      >
        <AppIcon name="history" :size="17" />對話紀錄
      </button>
    </header>

    <div class="columns">
      <section class="card chat" aria-label="營運助理對話">
        <div class="chat-head">
          <span class="mark"><AppIcon name="headset" :size="22" /></span>
          <div>
            <strong>營運助理</strong>
            <small>從提問開始，掌握每一筆營運細節</small>
          </div>
          <span class="quiet"><AppIcon name="doc" :size="15" />回答附有資料來源</span>
        </div>

        <div
          ref="messagePane"
          class="messages"
          role="log"
          aria-label="對話內容"
          aria-live="polite"
          aria-relevant="additions"
        >
          <template v-if="showWelcome">
            <p class="divider">{{ todayLabel }}</p>
            <div class="welcome">
              <div class="welcome-head">
                <span class="mark large"><AppIcon name="headset" :size="28" /></span>
                <div>
                  <h2>您好，我是營運助理</h2>
                  <p>
                    {{ topics.length ? '請選擇查詢主題，或直接輸入問題。' : '請直接輸入問題。' }}
                  </p>
                </div>
              </div>
              <AssistantTopics v-if="topics.length" :topics="topics" :disabled="busy" @ask="ask" />
            </div>
          </template>

          <template v-else>
            <p v-if="isLoading" class="state loading-hint" role="status">載入中…</p>
            <div v-else-if="loadError" class="state error" role="alert">
              <p>{{ loadError }}</p>
              <button type="button" class="btn" @click="loadConversation(activeId)">
                重新載入
              </button>
            </div>
            <template v-else>
              <p class="divider">{{ conversation?.title ?? todayLabel }}</p>
              <template v-for="turn in conversation?.turns ?? []" :key="turn.id">
                <div class="message user">
                  <div class="bubble">{{ turn.question }}</div>
                </div>
                <article class="message">
                  <p class="speaker"><AppIcon name="headset" :size="15" />營運助理</p>
                  <AssistantAnswer :turn="turn" :sources="sources" :disabled="busy" @ask="ask" />
                </article>
              </template>
            </template>

            <template v-if="pendingHere">
              <div class="message user">
                <div class="bubble">{{ pending.question }}</div>
              </div>
              <p class="message loading" role="status">
                <AppIcon name="refresh" :size="15" class="spin" />查詢中，請稍候
              </p>
            </template>

            <template v-if="sendErrorHere">
              <div class="message user">
                <div class="bubble">{{ sendError.question }}</div>
              </div>
              <article class="message">
                <p class="speaker"><AppIcon name="headset" :size="15" />營運助理</p>
                <p class="send-error" role="alert">{{ sendError.message }}</p>
                <button
                  type="button"
                  class="retry"
                  :disabled="busy"
                  @click="ask(sendError.question)"
                >
                  重新提問
                </button>
              </article>
            </template>

            <article v-if="showTopics && topics.length" class="message">
              <p class="speaker"><AppIcon name="headset" :size="15" />營運助理</p>
              <AssistantTopics :topics="topics" :disabled="busy" @ask="ask" />
            </article>
          </template>
        </div>

        <form class="composer" @submit.prevent="ask(question)">
          <div class="composer-tools">
            <button
              v-if="topics.length"
              type="button"
              class="topics-btn"
              :disabled="busy"
              @click="toggleTopics"
            >
              <AppIcon name="grid" :size="15" />查詢主題
            </button>
            <span class="char-count mono">{{ question.length }} / {{ QUESTION_MAX_LENGTH }}</span>
          </div>
          <div class="input-wrap">
            <label class="sr-only" for="assistant-question">輸入問題</label>
            <textarea
              id="assistant-question"
              ref="input"
              v-model="question"
              rows="2"
              :maxlength="QUESTION_MAX_LENGTH"
              placeholder="請輸入問題，例如：目前有哪些訂單還沒出貨？"
              @keydown="questionKeydown"
            ></textarea>
            <button
              type="submit"
              class="send"
              aria-label="送出問題"
              :disabled="busy || !question.trim()"
            >
              <AppIcon name="send" :size="18" />
            </button>
          </div>
        </form>
      </section>

      <AssistantHistory
        v-if="!compact"
        class="card"
        :conversations="list"
        :total="total"
        :active-id="activeId"
        :is-loading="isListLoading"
        :error="listError"
        :has-more="page + 1 < totalPages"
        @select="selectConversation"
        @new="newConversation"
        @more="loadList(page + 1)"
        @reload="loadList(0)"
      />
    </div>

    <el-drawer
      v-if="compact"
      v-model="historyOpen"
      class="assistant-history-drawer"
      direction="rtl"
      size="min(320px, 92vw)"
      :with-header="false"
      append-to-body
    >
      <AssistantHistory
        :conversations="list"
        :total="total"
        :active-id="activeId"
        :is-loading="isListLoading"
        :error="listError"
        :has-more="page + 1 < totalPages"
        closable
        @select="selectConversation"
        @new="newConversation"
        @more="loadList(page + 1)"
        @reload="loadList(0)"
        @close="historyOpen = false"
      />
    </el-drawer>
  </div>
</template>

<style scoped>
.assistant {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 28px);
  min-height: 520px;
  padding-top: 2px;
  font-variant-numeric: tabular-nums;
  color: var(--ink);
}

.page-head {
  display: flex;
  flex: none;
  align-items: flex-end; /* 標題和詳情頁的標題（客戶名稱、單號）同一個高度 */
  justify-content: space-between;
  gap: 6px 16px;
  min-height: calc(var(--bar-h) + var(--title-space)); /* 上面留和詳情頁「頁面位置」一樣的高度 */
  margin-bottom: calc(var(--gap) + var(--head-gap));
  padding: 0 var(--tools-w) 0 4px;
}

/* 大標：同清單頁（ListPage）的大小與粗細 */
.page-head h1 {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: var(--accent-strong);
}

.history-open {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: #fff;
  font-size: 14px;
  color: var(--accent-strong);
}

.history-open:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.columns {
  display: grid;
  flex: 1;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: var(--gap);
  min-height: 0;
}

.chat {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}

.chat-head {
  display: flex;
  flex: none;
  align-items: center;
  gap: 11px;
  padding: 14px 22px;
  border-bottom: 1px solid var(--line);
}

.chat-head strong {
  display: block;
  font-size: 17.5px;
  font-weight: 600;
}

.chat-head small {
  display: block;
  font-size: 15.5px;
  line-height: 1.4;
  color: var(--ink-2);
}

.quiet {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-left: auto;
  font-size: 15.5px;
  color: var(--ink-2);
}

.mark {
  display: grid;
  flex: none;
  place-items: center;
  width: 36px;
  height: 36px;
  border-radius: var(--r-sm);
  background: var(--accent-soft);
  color: var(--accent);
}

.mark.large {
  width: 48px;
  height: 48px;
}

.messages {
  flex: 1;
  min-height: 0;
  padding: 22px 28px 28px;
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}

.messages:hover {
  scrollbar-color: var(--line) transparent;
}

.divider {
  margin-bottom: 22px;
  font-size: 15px;
  text-align: center;
  color: var(--ink-3);
  overflow-wrap: anywhere;
}

.welcome {
  max-width: 680px;
  margin: 0 auto;
}

.welcome-head {
  display: flex;
  align-items: center;
  gap: 13px;
  margin-bottom: 22px;
}

.welcome h2 {
  margin-bottom: 2px;
  font-size: 24px;
  font-weight: 600;
}

.welcome-head p {
  font-size: 16.5px;
  color: var(--ink-2);
}

.message {
  max-width: 740px;
  margin: 0 auto 24px;
}

.message.user {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 18px;
}

.bubble {
  max-width: 85%;
  padding: 9px 14px;
  border-radius: 12px 12px 3px 12px;
  background: var(--accent-strong);
  font-size: 17px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: #fff;
}

.speaker {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  font-size: 15px;
  color: var(--ink-2);
}

.speaker .icon {
  color: var(--accent);
}

.loading {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16.5px;
  color: var(--ink-2);
}

.spin {
  color: var(--accent);
  animation: spin 1.2s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.send-error {
  font-size: 17px;
  line-height: 1.8;
  color: var(--danger);
}

.retry {
  margin-top: 10px;
  padding: 6px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-xs);
  background: #fff;
  font-size: 16px;
  color: var(--accent);
}

.retry:hover:not(:disabled) {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.state {
  max-width: 740px;
  margin: 0 auto;
  font-size: 16.5px;
  color: var(--ink-3);
}

.state.error p {
  margin-bottom: 8px;
  color: var(--danger);
}

.composer {
  flex: none;
  /* 下方保留原本說明文字的高度，輸入框位置不變 */
  padding: 12px 20px 36px;
  border-top: 1px solid var(--line);
  background: #fff;
}

.composer-tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.topics-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 0;
  border: 0;
  background: none;
  font-size: 16.5px;
  color: var(--accent);
  font-weight: 600;
}

.topics-btn:hover:not(:disabled) {
  text-decoration: underline;
  text-underline-offset: 4px;
}

.char-count {
  font-size: 15px;
  color: var(--ink-3);
}

.input-wrap {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  padding: 9px 10px 9px 13px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
}

.input-wrap:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 1px var(--accent);
}

textarea {
  flex: 1;
  min-width: 0;
  height: 50px;
  max-height: 120px;
  padding: 0;
  border: 0;
  outline: none;
  background: none;
  font: inherit;
  font-size: 17px;
  line-height: 1.6;
  color: var(--ink);
  resize: none;
}

textarea::placeholder {
  color: var(--ink-3);
}

.send {
  display: grid;
  flex: none;
  place-items: center;
  width: 35px;
  height: 35px;
  border: 0;
  border-radius: var(--r-sm);
  background: var(--accent-strong);
  color: #fff;
}

.send:hover:not(:disabled) {
  background: var(--accent);
}

button:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

:is(.history-open, .retry, .topics-btn, .send):focus-visible {
  outline: 2px solid var(--accent-strong);
  outline-offset: 2px;
}

@media (prefers-reduced-motion: reduce) {
  .spin {
    animation: none;
  }
}

@media (max-width: 900px) {
  .assistant {
    height: auto;
  }

  .chat {
    height: max(520px, 78vh);
  }

  .messages {
    padding-inline: 16px;
  }

  .quiet {
    display: none;
  }
}

@media (max-width: 1100px) {
  .columns {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
