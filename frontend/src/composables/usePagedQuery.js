import { computed, onScopeDispose, ref, shallowRef } from 'vue'

/**
 * 後端分頁的查詢，一次查一頁；每頁筆數與排序用後端的預設，不自己把全部讀完。
 * 用法：const { rows, data, isLoading, error, currentPage, reload } = usePagedQuery((page) => fetchXxx({ ...條件, page }))
 * - load(page)：查第幾頁（從 0 開始，後端的頁碼），回傳後端的分頁結果
 * - data：後端的分頁結果（totalElements、size…）；rows：這一頁的資料
 * - reload(page)：查第幾頁（從 1 開始，畫面的頁碼）；不給就重查目前這一頁
 * - immediate: false 時不會自動查（例如沒有查看權限）
 */
export function usePagedQuery(load, { immediate = true } = {}) {
  const data = shallowRef(null)
  const error = shallowRef(null)
  const isLoading = ref(false)
  const currentPage = ref(1) // 畫面從 1 開始，後端從 0 開始
  let requestId = 0 // 只採用最後一次查詢的結果

  async function reload(page = currentPage.value) {
    const id = ++requestId
    isLoading.value = true
    error.value = null
    try {
      const result = await load(page - 1)
      if (id !== requestId) return
      // 撤銷或覆核後，原本的最後一頁可能不見了，改查後端回報的最後一頁
      const lastPage = Math.max(1, result.totalPages)
      if (page > lastPage) return await reload(lastPage)
      data.value = result
      currentPage.value = result.page + 1
    } catch (e) {
      if (id === requestId) error.value = e
    } finally {
      if (id === requestId) isLoading.value = false
    }
  }

  onScopeDispose(() => {
    requestId += 1
  })
  if (immediate) reload()

  return {
    data,
    error,
    isLoading,
    currentPage,
    reload,
    rows: computed(() => data.value?.content ?? []),
  }
}
