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

        @JsonPropertyDescription("嚴重程度")
        Severity severity,

        @JsonPropertyDescription("引用輸入裡支持這項建議的數字並說明是哪個指標")
        String evidence,

        @JsonPropertyDescription("相關來源的 refId，只能用輸入 sources 裡的值；只談整體指標、沒有具體對象時可以是空陣列")
        List<String> sourceReferenceIds,

        @JsonPropertyDescription("建議由哪個部門處理；需要跨部門協調或取捨時填 MANAGEMENT")
        OwnerRole ownerRole
) {
}
