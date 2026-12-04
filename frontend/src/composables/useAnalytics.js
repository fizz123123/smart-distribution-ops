import { onBeforeUnmount, reactive } from 'vue'

import { fetchAnalytics } from '@/api/analytics'

// 會跟著所選期間改變的分析；其他（缺貨、應收）只看目前狀態，換期間不用重查
const PERIOD_RESOURCES = ['overview', 'sales', 'cooling']

/**
 * 儀表板的五支分析資料。同一支資料會被好幾個分頁籤和圖表共用，所以集中在這裡：查過就不再查，
 * 換期間時把跟期間有關的清掉重查；比較晚回來的舊請求不能蓋掉新期間的結果。
 * 用法：const { resources, load, invalidatePeriod } = useAnalytics(getPeriod, canRead)
 * - resources[名字]：{ data, loading, error }
 * - load(名字, force)：需要時才查；force 是重新載入
 * - invalidatePeriod()：期間改了，清掉跟期間有關的資料
 * @param getPeriod () => ({ from, to }) 或 {}（用後端的預設期間）
 * @param canRead (名字) => 有沒有權限看這支分析；沒有就不查
 */
export function useAnalytics(getPeriod, canRead) {
  const resources = reactive(
    Object.fromEntries(
      ['overview', 'sales', 'shortage', 'cooling', 'receivable'].map((key) => [
        key,
        { data: null, loading: false, error: '' },
      ]),
    ),
  )
  const pending = new Map()
  const controllers = new Map()
  let disposed = false

  async function load(key, force = false) {
    if (!canRead(key) || disposed) return
    const state = resources[key]
    if (!force && state.data) return state.data
    if (!force && pending.has(key)) return pending.get(key)

    controllers.get(key)?.abort()
    const controller = new AbortController()
    controllers.set(key, controller)
    state.loading = true
    state.error = ''
    const params = PERIOD_RESOURCES.includes(key) ? getPeriod() : {}
    const promise = fetchAnalytics(key, params, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted && !disposed) state.data = data
        return data
      })
      .catch((error) => {
        if (!controller.signal.aborted && !disposed) {
          state.error = error.message || '資料載入失敗，請重新載入。'
        }
      })
      .finally(() => {
        if (controllers.get(key) === controller) {
          state.loading = false
          pending.delete(key)
        }
      })
    pending.set(key, promise)
    return promise
  }

  function invalidatePeriod() {
    for (const key of PERIOD_RESOURCES) {
      controllers.get(key)?.abort()
      pending.delete(key)
      Object.assign(resources[key], { data: null, error: '', loading: false })
    }
  }

  onBeforeUnmount(() => {
    disposed = true
    controllers.forEach((controller) => controller.abort())
  })

  return { resources, load, invalidatePeriod }
}
