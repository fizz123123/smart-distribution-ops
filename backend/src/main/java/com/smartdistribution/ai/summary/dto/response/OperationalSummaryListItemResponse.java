package com.smartdistribution.ai.summary.dto.response;

import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse.Filters;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse.RequestedBy;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import com.smartdistribution.ai.summary.entity.SummarySection;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 摘要清單的一筆；不含輸入快照與分析項目，要看內容再查單筆
 */
public record OperationalSummaryListItemResponse(
        Long id,
        OperationalSummaryStatus status,
        LocalDate from,
        LocalDate to,
        Filters filters,
        List<SummarySection> sections,
        String headline, //總結的第一句；不是 COMPLETED 時為 null
        AiFailureReason failureReason,
        RequestedBy requestedBy,
        Instant requestedAt,
        Instant finishedAt
) {
}
