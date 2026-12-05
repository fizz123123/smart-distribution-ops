package com.smartdistribution.ai.common.output;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * AI 的一項建議行動：Finding 的欄位再加上負責部門
 * 另外定義一個 record，而不是讓 Finding 多一個可以是 null 的欄位：OpenAI 的嚴格 schema 要求每個欄位都必填
 */
public record RecommendedAction(
        @JsonPropertyDescription("一句話說明要做什麼，20 字以內")
        String title,

        @JsonPropertyDescription("為什麼要做、做了能避免什麼，2～3 句")
        String description,

        //enum 欄位不加 @JsonPropertyDescription：OpenAI 不允許 $ref 旁邊有說明，說明寫在 enum 上
        Severity severity,

        @JsonPropertyDescription("""
                只寫支持這項建議的輸入事實與數字，用中文指標名稱說明是哪個指標；\
                不寫建議或推測，那些寫在 description""")
        String evidence,

        @JsonPropertyDescription("""
                相關的客戶代碼、料號代碼、供應商代碼、單號，原樣照抄輸入裡的值；\
                只談整體指標、沒有具體對象時可以是空陣列""")
        List<String> sourceReferenceIds,

        //說明寫在 OwnerRole 上，原因同 severity
        OwnerRole ownerRole
) {
}
