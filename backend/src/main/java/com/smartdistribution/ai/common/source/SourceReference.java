package com.smartdistribution.ai.common.source;

/**
 * 一筆可以點回系統的來源；AI 用 refId 引用，前端用類型與 ID 組連結
 */
public record SourceReference(
        String refId, //代碼或單號，和 code 相同，例如 CUS-000012；改版前的紀錄是 CUSTOMER:12 這種格式
        SourceType type,
        Long id,
        String code, //客戶代碼、料號、單號
        String name //客戶、料號、供應商名稱；單據沒有名稱時為 null
) {
}
