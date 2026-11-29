package com.smartdistribution.ai.common.output;

import com.fasterxml.jackson.annotation.JsonClassDescription;

/**
 * AI 結論的嚴重程度；判斷標準寫在各功能的系統提示詞
 * 說明放在 enum 上：會出現在 schema 的定義裡，OpenAI 才接受（欄位上的說明會和 $ref 衝突）
 */
@JsonClassDescription("嚴重程度：HIGH 本週內要處理，MEDIUM 本月內要追蹤，LOW 值得注意但暫時不用處理")
public enum Severity {
    HIGH,   //本週內要處理，否則會影響交貨、營收或收款
    MEDIUM, //本月內要追蹤
    LOW     //值得注意，暫時不用處理
}
