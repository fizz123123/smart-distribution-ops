package com.smartdistribution.ai.summary.output;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.smartdistribution.ai.common.output.Finding;
import com.smartdistribution.ai.common.output.RecommendedAction;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * AI 回傳的營運摘要；Spring AI 依這個 record 產生 JSON schema 交給 OpenAI，OpenAI 保證輸出符合結構
 * 欄位說明模型會讀到；詳細的寫法規則在系統提示詞
 */
public record OperationalSummaryOutput(
        @JsonPropertyDescription("3～5 句的總結，先講最需要處理的事，再講整體狀況")
        String executiveSummary,

        @JsonPropertyDescription("和前期比較，變化最大、最值得注意的事實，最多 5 項")
        List<Finding> importantChanges,

        @JsonPropertyDescription("現在不處理，接下來會影響交貨、營收或收款的情況，最多 5 項")
        List<Finding> risks,

        @JsonPropertyDescription("重要變化或風險的可能原因，要有輸入裡的數字支撐，最多 5 項")
        List<Finding> possibleCauses,

        @JsonPropertyDescription("建議的處理事項，依先後順序排列，最該先做的放第一個，最多 5 項")
        List<RecommendedAction> recommendedActions,

        @JsonPropertyDescription("讀這份摘要要知道的資料限制；沒有就給空陣列")
        List<String> dataLimitations
) {

    /**
     * OpenAI 的原生 Structured Output 已經保證結構，這裡再擋一次空值，避免換模型或回應被截斷時存進殘缺的摘要
     * 方法名稱不用 is、get 開頭，JSON 轉換與產生 schema 時才不會被當成欄位
     *
     * @return 必填的欄位都有值
     */
    public boolean hasRequiredFields() {
        if (executiveSummary == null || executiveSummary.isBlank()
                || importantChanges == null || risks == null || possibleCauses == null
                || recommendedActions == null || dataLimitations == null) {
            return false;
        }

        boolean findingsComplete = Stream.of(importantChanges, risks, possibleCauses)
                .flatMap(List::stream)
                .allMatch(finding -> finding != null
                        && finding.title() != null
                        && finding.severity() != null
                        && finding.sourceReferenceIds() != null);
        boolean actionsComplete = recommendedActions.stream()
                .allMatch(action -> action != null
                        && action.title() != null
                        && action.severity() != null
                        && action.ownerRole() != null
                        && action.sourceReferenceIds() != null);

        return findingsComplete && actionsComplete;
    }

    /**
     * @return 所有項目引用的來源編號，不重複，依出現順序
     */
    public Set<String> citedRefIds() {
        Stream<List<String>> findingRefs = Stream.of(importantChanges, risks, possibleCauses)
                .flatMap(List::stream)
                .map(Finding::sourceReferenceIds);
        Stream<List<String>> actionRefs = recommendedActions.stream()
                .map(RecommendedAction::sourceReferenceIds);

        return Stream.concat(findingRefs, actionRefs)
                .flatMap(List::stream)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
