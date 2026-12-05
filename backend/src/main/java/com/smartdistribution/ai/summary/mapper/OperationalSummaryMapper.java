package com.smartdistribution.ai.summary.mapper;

import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryListItemResponse;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse.Filters;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse.RequestedBy;
import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.output.OperationalSummaryOutput;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * 摘要紀錄 → API 回應；存在資料庫的 JSON 在這裡轉回物件
 */
@Component
@RequiredArgsConstructor
public class OperationalSummaryMapper {

    //還沒完成或失敗時用：分析項目都是空的
    private static final OperationalSummaryOutput NO_OUTPUT = new OperationalSummaryOutput(
            null, List.of(), List.of(), List.of(), List.of(), List.of()
    );

    private final JsonMapper jsonMapper;

    /**
     * @param summary         摘要紀錄
     * @param requestedByName 產生者姓名
     * @return 完整內容；FAILED 時即使有能解析的輸出也不回傳，避免前端當成正式摘要顯示
     */
    public OperationalSummaryResponse toResponse(OperationalSummary summary, String requestedByName) {
        OperationalSummaryInput input = jsonMapper.readValue(summary.getInputJson(), OperationalSummaryInput.class);
        OperationalSummaryOutput output = completedOutputOf(summary);
        SourceCatalog catalog = SourceCatalog.fromJson(summary.getSourceReferencesJson(), jsonMapper);

        return new OperationalSummaryResponse(
                summary.getId(),
                summary.getStatus(),
                summary.getPeriodFrom(),
                summary.getPeriodTo(),
                summary.getPreviousFrom(),
                summary.getPreviousTo(),
                filtersOf(summary),
                summary.getSections(),
                output.executiveSummary(),
                output.importantChanges(),
                output.risks(),
                output.possibleCauses(),
                output.recommendedActions(),
                output.dataLimitations(),
                catalog.referencesOf(output.citedRefIds()),
                summary.getFailureReason(),
                summary.getErrorMessage(),
                summary.getModel(),
                summary.getPromptVersion(),
                new RequestedBy(summary.getRequestedBy(), requestedByName),
                summary.getRequestedAt(),
                summary.getFinishedAt(),
                input
        );
    }

    /**
     * @param summary         摘要紀錄
     * @param requestedByName 產生者姓名
     * @return 清單的一筆，不含輸入與分析項目
     */
    public OperationalSummaryListItemResponse toListItem(OperationalSummary summary, String requestedByName) {
        return new OperationalSummaryListItemResponse(
                summary.getId(),
                summary.getStatus(),
                summary.getPeriodFrom(),
                summary.getPeriodTo(),
                filtersOf(summary),
                summary.getSections(),
                headlineOf(completedOutputOf(summary).executiveSummary()),
                summary.getFailureReason(),
                new RequestedBy(summary.getRequestedBy(), requestedByName),
                summary.getRequestedAt(),
                summary.getFinishedAt()
        );
    }

    private OperationalSummaryOutput completedOutputOf(OperationalSummary summary) {
        if (summary.getStatus() != OperationalSummaryStatus.COMPLETED) {
            return NO_OUTPUT;
        }
        return jsonMapper.readValue(summary.getOutputJson(), OperationalSummaryOutput.class);
    }

    private static Filters filtersOf(OperationalSummary summary) {
        return new Filters(summary.getCustomerId(), summary.getCompanyItemId(), summary.getResponsibleSalesUserId());
    }

    //總結的第一句，含句號；沒有句號就是整段
    private static String headlineOf(String executiveSummary) {
        if (executiveSummary == null) {
            return null;
        }

        int end = executiveSummary.indexOf('。');
        return end < 0 ? executiveSummary : executiveSummary.substring(0, end + 1);
    }
}
