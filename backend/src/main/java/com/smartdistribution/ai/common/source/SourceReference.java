package com.smartdistribution.ai.common.source;

/**
 * 一筆可以點回系統的來源；AI 只拿得到 refId，其他欄位給前端組連結與顯示
 */
public record SourceReference(
        String refId, //例如 CUSTOMER:12
        SourceType type,
        Long id,
        String code, //客戶代碼、料號、單號
        String name //客戶、料號、供應商名稱；單據沒有名稱時為 null
) {
}
