package com.smartdistribution.ai.summary.dto.response;

import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.common.output.Finding;
import com.smartdistribution.ai.common.output.RecommendedAction;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 一份營運摘要的完整內容
 * 只有 COMPLETED 時才有分析項目；GENERATING、FAILED 時分析項目是空陣列、executiveSummary 是 null
 */
public record OperationalSummaryResponse(
        Long id,
        OperationalSummaryStatus status,
        LocalDate from,
        LocalDate to,
        LocalDate previousFrom,
        LocalDate previousTo,
        Filters filters,
        List<SummarySection> sections,
        String executiveSummary,
        List<Finding> importantChanges,
        List<Finding> risks,
        List<Finding> possibleCauses,
        List<RecommendedAction> recommendedActions,
        List<String> dataLimitations,
        List<SourceReference> sourceReferences, //只含這份摘要實際引用到的來源，前端依類型組成站內連結
        AiFailureReason failureReason,
        String errorMessage, //可以直接顯示
        String model,
        String promptVersion,
        RequestedBy requestedBy,
        Instant requestedAt,
        Instant finishedAt,
        OperationalSummaryInput input //送給 AI 的輸入快照
) {

    public record Filters(
            Long customerId,
            Long companyItemId,
            Long responsibleSalesUserId
    ) {
    }

    public record RequestedBy(
            Long id,
            String name
    ) {
    }
}
