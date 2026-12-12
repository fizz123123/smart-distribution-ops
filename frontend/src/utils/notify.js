// 全站提示訊息（上方小方塊，幾秒後自動消失）。使用 Element Plus 的 ElMessage，畫面統一呼叫這裡。
// 停留時間：成功 4.5 秒；錯誤要看懂原因，停 6 秒，並且可以按叉叉提早關掉。
import { ElMessage } from 'element-plus'

export const notify = {
  success: (message) => ElMessage.success({ message, grouping: true, duration: 4500 }),
  error: (message) => ElMessage.error({ message, grouping: true, duration: 6000, showClose: true }),
}
