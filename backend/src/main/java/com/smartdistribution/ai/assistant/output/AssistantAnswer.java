package com.smartdistribution.ai.assistant.output;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * AI 回傳的一輪回答；Spring AI 依這個 record 產生 JSON schema 交給 OpenAI，OpenAI 保證輸出符合結構
 * 欄位說明模型會讀到；詳細的寫法規則在系統提示詞
 */
public record AssistantAnswer(
        @JsonPropertyDescription("""
                回答使用者的問題：先用一兩句直接回答，再列 2～5 個重點，每個重點一行、以「・」開頭；\
                拒絕或沒有權限時一兩句就好。不寫英文；客戶、供應商只寫名稱，料號寫「名稱（料號代碼）」
                """)
        String answer,

        @JsonPropertyDescription("""
                回答談到的客戶代碼、料號代碼、單號，原樣照抄工具結果裡的值，或這段對話前面的回答引用過的；\
                使用者問題裡的單號沒有用工具查過就不能填；沒有具體對象、拒絕或沒有呼叫工具時給空陣列
                """)
        List<String> sourceReferenceIds,

        @JsonPropertyDescription("""
                畫面會做成按鈕，使用者點了就把這句話當成他的下一個問題送出；所以要寫成使用者問你的句子，\
                例如「宏達五金行的應收狀況呢？」，不能寫成「要我……嗎？」。最多 3 個，只能是查得到資料的營運問題；\
                沒有就給空陣列
                """)
        List<String> followUpQuestions
) {

    /**
     * OpenAI 的原生 Structured Output 已經保證格式；這裡只擋會讓後面的程式出錯、或顯示出空白回答的空值
     * 方法名稱不用 is、get 開頭，JSON 轉換與產生 schema 時才不會被當成欄位
     *
     * @return 回答不是空白，兩個清單都有值
     */
    public boolean hasRequiredFields() {
        return answer != null && !answer.isBlank()
                && sourceReferenceIds != null
                && followUpQuestions != null;
    }
}
