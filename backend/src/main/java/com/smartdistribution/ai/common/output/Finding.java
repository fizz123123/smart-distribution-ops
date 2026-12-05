package com.smartdistribution.ai.common.output;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * AI 的一項結論，例如一個重要變化、一個風險或一個可能原因
 * 欄位說明會放進送給 OpenAI 的 JSON schema，模型會讀到，所以寫成給模型看的指示
 */
public record Finding(
        @JsonPropertyDescription("一句話的標題，20 字以內")
        String title,

        @JsonPropertyDescription("說明這件事和它的影響，2～3 句")
        String description,

        //enum 欄位不加 @JsonPropertyDescription：OpenAI 不允許 $ref 旁邊有說明，說明寫在 enum 上
        Severity severity,

        //text block 行尾的反斜線代表接續下一行、不換行，送給模型的是一整行
        @JsonPropertyDescription("""
                只寫輸入裡的事實與數字，用中文指標名稱說明是哪個指標；不寫推測、影響或建議，\
                那些寫在 description。例如：本期營收 1,250,000 元，前期 1,480,000 元，變化 -15.5%；\
                可用量 120 支，低於安全庫存 300 支""")
        String evidence,

        @JsonPropertyDescription("""
                相關的客戶代碼、料號代碼、供應商代碼、單號，原樣照抄輸入裡的值；\
                只談整體指標、沒有具體對象時可以是空陣列""")
        List<String> sourceReferenceIds
) {
}
