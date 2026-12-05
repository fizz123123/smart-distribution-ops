package com.smartdistribution.ai.common.call;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * AI 功能失敗的原因；三個 AI 功能共用同一套分類，前端的顯示方式也一致
 * message 可以直接顯示給使用者
 */
@Getter
@RequiredArgsConstructor
public enum AiFailureReason {
    AI_CALL_FAILED("AI 服務暫時無法使用，請稍後再產生一次。"),    //逾時、連線失敗、OpenAI 回錯誤
    AI_OUTPUT_INVALID("AI 回傳的內容不完整，請再產生一次。"),    //不是 JSON、缺少必填欄位
    AI_SOURCE_INVALID("AI 引用了這次資料以外的來源，結果不可信，請再產生一次。"),  //引用的代號不在這次的清單裡
    INTERRUPTED("產生途中系統重新啟動，請再產生一次。");          //背景工作沒有做完

    private final String message;
}
