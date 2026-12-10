import { onBeforeUnmount, ref, watch } from 'vue'

// 數字跳動：數字從目前顯示的值跑到新的值（0.8 秒，慢慢起步、中間等速、最後放慢），用在營運分析的大數字。
// 不是數字（null、文字）或使用者的系統設定「減少動態效果」時直接顯示，不跑動畫。
// 動畫結束時顯示的是原本傳進來的值，格式化後和不跑動畫時完全一樣。
const DURATION = 800
const UPDATE_INTERVAL = 60 // 毫秒：畫面上的數字多久換一次

const prefersReducedMotion = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches

/**
 * @param source 回傳要顯示的數字的函式，例如 () => props.value
 * @returns 目前要顯示的值（ref）
 */
export function useCountUp(source) {
  const shown = ref(null)
  let frame = 0

  function stop() {
    cancelAnimationFrame(frame)
    frame = 0
  }

  watch(
    source,
    (target) => {
      stop()
      const to = Number(target)
      const isNumber =
        target !== null && target !== undefined && target !== '' && Number.isFinite(to)
      if (!isNumber || prefersReducedMotion()) {
        shown.value = target
        return
      }
      const current = Number(shown.value)
      const from = shown.value !== null && Number.isFinite(current) ? current : 0
      const startedAt = performance.now()
      // 中途的數字只取前三位有效數字（例如 1,280,500 以 1,000 為一階），尾數固定是 0，
      // 而且每 0.06 秒才換一次；不然每一格畫面所有位數都在變，看起來會一直閃
      const distance = Math.abs(to - from)
      const unit = distance >= 1 ? 10 ** Math.max(0, Math.floor(Math.log10(distance)) - 2) : 1
      let lastShownAt = 0
      shown.value = from
      const step = (now) => {
        const progress = Math.min((now - startedAt) / DURATION, 1)
        if (progress === 1) {
          shown.value = target
          return
        }
        if (now - lastShownAt >= UPDATE_INTERVAL) {
          // 起步和結尾放慢、中段接近等速：整段都看得到數字在跑，不會一開始就衝到接近終點
          const eased = progress < 0.5 ? 2 * progress ** 2 : 1 - (-2 * progress + 2) ** 2 / 2
          shown.value = Math.round((from + (to - from) * eased) / unit) * unit
          lastShownAt = now
        }
        frame = requestAnimationFrame(step)
      }
      frame = requestAnimationFrame(step)
    },
    { immediate: true },
  )

  onBeforeUnmount(stop)
  return shown
}
