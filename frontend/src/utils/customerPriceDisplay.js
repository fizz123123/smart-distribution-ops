// 價格版本的顯示狀態：審核狀態（status）加上後端依今天算出的效期狀態（effectiveState）。
// 後端只在 ACTIVE、REPLACED 給 effectiveState（UPCOMING 待生效、EFFECTIVE 生效中、EXPIRED 已截止），
// 以台北時區的今天判斷；前端不自己和今天比日期。
import { todayDate } from './format'

// 今天真的有效的價格。REPLACED 在新版本生效前也可能還在生效，所以不能只看 status === 'ACTIVE'。
export const isEffectivePrice = (price) =>
  ['ACTIVE', 'REPLACED'].includes(price.status) && price.effectiveState === 'EFFECTIVE'

// 狀態標籤的文字與色調（給 StatusTag 的 label、tone）
export function priceDisplayState(price) {
  const states = {
    PENDING_REVIEW: ['待覆核', 'warning'],
    REJECTED: ['已駁回', 'danger'],
    REVOKED: ['已撤銷', 'danger'],
    UPCOMING: ['待生效', 'info'],
    EFFECTIVE: ['生效中', 'success'],
    EXPIRED: ['已截止', 'neutral'],
    REPLACED: ['已取代', 'neutral'],
    ACTIVE: ['已核准', 'info'],
  }
  const key = ['ACTIVE', 'REPLACED'].includes(price.status)
    ? price.effectiveState || price.status
    : price.status
  const [label, tone] = states[key] || [price.status, 'neutral']
  return { label, tone }
}

// 畫面的「資料檢視日」：台北時間的今天
export const viewDate = todayDate
