package com.smartdistribution.ai.common.output;

/**
 * AI 結論的嚴重程度；判斷標準寫在各功能的系統提示詞
 */
public enum Severity {
    HIGH,   //本週內要處理，否則會影響交貨、營收或收款
    MEDIUM, //本月內要追蹤
    LOW     //值得注意，暫時不用處理
}
