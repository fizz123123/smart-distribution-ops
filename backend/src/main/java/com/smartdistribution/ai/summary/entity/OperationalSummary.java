package com.smartdistribution.ai.summary.entity;

import com.smartdistribution.ai.common.call.AiFailureReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 一次營運摘要的紀錄：送給 AI 的輸入、AI 的輸出、模型與 token 數；失敗也存
 * 狀態只會從 GENERATING 變成 COMPLETED 或 FAILED，之後不再改變
 * 不繼承 TimestampedEntity：按下產生、完成的時間有明確的業務意思，用自己的欄位
 */
@Getter
@Entity
@Table(
        name = "ai_operational_summary",
        indexes = @Index(name = "idx_ai_operational_summary_requested_by", columnList = "requested_by, status")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperationalSummary {

    private static final int ERROR_MESSAGE_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OperationalSummaryStatus status;

    //實際使用的本期與前期
    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "previous_from", nullable = false)
    private LocalDate previousFrom;

    @Column(name = "previous_to", nullable = false)
    private LocalDate previousTo;

    //篩選條件，沒篩選為 null
    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "company_item_id")
    private Long companyItemId;

    @Column(name = "responsible_sales_user_id")
    private Long responsibleSalesUserId;

    //這次包含的區塊，逗號分隔，例如 SALES,SHORTAGE；用 getSections() 取得清單
    @Getter(AccessLevel.NONE)
    @Column(nullable = false, length = 100)
    private String sections;

    //送給 AI 的完整輸入，就是當時的資料快照
    @Column(name = "input_json", nullable = false, columnDefinition = "json")
    private String inputJson;

    //這次可以引用的來源，已經組好的 SourceReference；檢查 AI 的引用、組成回應的來源都用這份
    //不放在輸入裡：裡面有資料庫 ID 與類型，模型不需要看到；改版前的紀錄為 null
    @Column(name = "source_references_json", columnDefinition = "json")
    private String sourceReferencesJson;

    //AI 的輸出；呼叫失敗或無法解析時為 null
    @Column(name = "output_json", columnDefinition = "json")
    private String outputJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_reason", length = 30)
    private AiFailureReason failureReason;

    //可以直接顯示給使用者的失敗訊息
    @Column(name = "error_message", length = ERROR_MESSAGE_LENGTH)
    private String errorMessage;

    //OpenAI 實際回應的模型名稱
    @Column(length = 100)
    private String model;

    @Column(name = "prompt_version", nullable = false, length = 20)
    private String promptVersion;

    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    //產生者的 ID；不建立 JPA 關聯，和稽核紀錄相同
    @Column(name = "requested_by", nullable = false)
    private Long requestedBy;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    //完成或失敗的時間；GENERATING 時為 null
    @Column(name = "finished_at")
    private Instant finishedAt;

    public OperationalSummary(
            LocalDate periodFrom,
            LocalDate periodTo,
            LocalDate previousFrom,
            LocalDate previousTo,
            Long customerId,
            Long companyItemId,
            Long responsibleSalesUserId,
            List<SummarySection> sections,
            String inputJson,
            String sourceReferencesJson,
            String promptVersion,
            Long requestedBy,
            Instant requestedAt
    ) {
        this.status = OperationalSummaryStatus.GENERATING;
        this.periodFrom = periodFrom;
        this.periodTo = periodTo;
        this.previousFrom = previousFrom;
        this.previousTo = previousTo;
        this.customerId = customerId;
        this.companyItemId = companyItemId;
        this.responsibleSalesUserId = responsibleSalesUserId;
        this.sections = sections.stream().map(Enum::name).collect(Collectors.joining(","));
        this.inputJson = inputJson;
        this.sourceReferencesJson = sourceReferencesJson;
        this.promptVersion = promptVersion;
        this.requestedBy = requestedBy;
        this.requestedAt = requestedAt;
    }

    /**
     * @return 這次包含的區塊，依 SummarySection 的順序
     */
    public List<SummarySection> getSections() {
        return Arrays.stream(sections.split(","))
                .map(SummarySection::valueOf)
                .toList();
    }

    public boolean isGenerating() {
        return status == OperationalSummaryStatus.GENERATING;
    }

    /**
     * 記下 AI 的回應；之後檢查不通過時仍保留，方便事後查原因
     *
     * @param outputJson       AI 的輸出
     * @param model            實際的模型名稱
     * @param promptTokens     輸入用掉的 token
     * @param completionTokens 輸出用掉的 token
     */
    public void recordAiResponse(String outputJson, String model, Integer promptTokens, Integer completionTokens) {
        requireGenerating();
        this.outputJson = outputJson;
        this.model = model;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
    }

    /**
     * AI 的輸出通過檢查
     *
     * @param finishedAt 完成時間
     */
    public void complete(Instant finishedAt) {
        requireGenerating();
        this.status = OperationalSummaryStatus.COMPLETED;
        this.finishedAt = finishedAt;
    }

    /**
     * 產生失敗；已經記下的 AI 回應不清掉
     *
     * @param reason       失敗原因
     * @param errorMessage 可以直接顯示給使用者的訊息
     * @param finishedAt   失敗時間
     */
    public void fail(AiFailureReason reason, String errorMessage, Instant finishedAt) {
        requireGenerating();
        this.status = OperationalSummaryStatus.FAILED;
        this.failureReason = reason;
        //訊息可能帶著 AI 編出來的代號，太長就截斷，避免存檔失敗
        this.errorMessage = errorMessage.length() > ERROR_MESSAGE_LENGTH
                ? errorMessage.substring(0, ERROR_MESSAGE_LENGTH)
                : errorMessage;
        this.finishedAt = finishedAt;
    }

    private void requireGenerating() {
        if (!isGenerating()) {
            throw new IllegalStateException("營運摘要已經結束，不能再更新：" + id);
        }
    }
}
