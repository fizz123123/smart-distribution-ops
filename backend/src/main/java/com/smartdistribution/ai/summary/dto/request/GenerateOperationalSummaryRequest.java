package com.smartdistribution.ai.summary.dto.request;

import java.time.LocalDate;

/**
 * 產生營運摘要的條件，和儀表板總覽相同；前端把畫面上的條件原樣帶過來
 * 包含哪些區塊由後端依產生者的分析權限決定，不由前端指定
 */
public record GenerateOperationalSummaryRequest(
        LocalDate from, //和 to 一起不帶時是本月至今
        LocalDate to,
        Long customerId,
        Long companyItemId,
        Long responsibleSalesUserId
) {
}
