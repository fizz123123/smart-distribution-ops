import { onBeforeUnmount, ref, shallowRef } from 'vue'

import { fetchOperationalSummary } from '@/api/operationalSummaries'

// 查一份營運摘要；還在產生中就每 3 秒再查一次，直到完成或失敗（12 號文件 §10.2）。
// 換成別份時，舊的回應不覆蓋畫面。onSettled：產生中的摘要剛完成或失敗時呼叫，用來更新清單。
const POLL_MS = 3000

// 這次登入最後看的是哪一份摘要（只記編號），給營運摘要分頁離開再回來時顯示同一份。
// 用登入時取得的使用者物件當鍵：登出、重新登入或重新整理後物件都會換新，就查不到，回到不顯示。
export const lastViewedSummaries = new WeakMap()

export function useOperationalSummary({ onSettled } = {}) {
  const summary = shallowRef(null)
  const isLoading = ref(false)
  const error = ref('')
  let currentId = null
  let timer = null

  function stop() {
    clearTimeout(timer)
    timer = null
  }

  async function load(id, { quiet = false } = {}) {
    stop()
    currentId = id
    if (!quiet) {
      summary.value = null
      isLoading.value = true
      error.value = ''
    }
    try {
      const data = await fetchOperationalSummary(id)
      if (currentId !== id) return
      summary.value = data
      if (data.status === 'GENERATING') {
        timer = setTimeout(() => load(id, { quiet: true }), POLL_MS)
      } else if (quiet) {
        onSettled?.(data)
      }
    } catch (e) {
      if (currentId === id) error.value = e.message
    } finally {
      if (currentId === id) isLoading.value = false
    }
  }

  // 剛產生、後端回「產生中」的摘要：先顯示，再開始查
  function watchGenerating(created) {
    stop()
    currentId = created.id
    summary.value = created
    error.value = ''
    timer = setTimeout(() => load(created.id, { quiet: true }), POLL_MS)
  }

  onBeforeUnmount(stop)
  return { summary, isLoading, error, load, watchGenerating, stop }
}
