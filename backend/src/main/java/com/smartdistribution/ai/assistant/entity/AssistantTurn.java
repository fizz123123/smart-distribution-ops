package com.smartdistribution.ai.assistant.entity;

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

/**
 * 對話裡的一輪問答：問題、AI 的回答、引用的來源、這一輪查了哪些資料、模型與 token 數；失敗也存
 * 一問一答是同步的：建立後在同一個請求裡一定會呼叫 complete 或 fail，之後才存檔，所以資料庫裡的狀態一定有值
 * 寫法和營運摘要的紀錄相同：先記下 AI 的回應，檢查通過才完成
 */
@Getter
@Entity
@Table(
        name = "ai_assistant_turn",
        indexes = @Index(name = "idx_ai_assistant_turn_conversation", columnList = "conversation_id, id")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssistantTurn {

    private static final int ERROR_MESSAGE_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    //只存 ID，不建立 JPA 關聯
    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AssistantTurnStatus status;

    @Column(nullable = false, length = 500)
    private String question;

    //AI 的輸出；呼叫失敗或無法解析時為 null
    @Column(name = "answer_json", columnDefinition = "json")
    private String answerJson;

    //這一輪引用到的來源，已經組好的 SourceReference；顯示用，也是下一輪可以引用的來源
    @Column(name = "source_references_json", columnDefinition = "json")
    private String sourceReferencesJson;

    //每次工具呼叫的工具、參數與完整結果：這一輪 AI 看到了什麼，全在這裡
    @Column(name = "tool_calls_json", nullable = false, columnDefinition = "json")
    private String toolCallsJson;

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

    //整輪所有模型呼叫的合計，含查工具的那幾次
    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    @Column(name = "asked_at", nullable = false)
    private Instant askedAt;

    @Column(name = "finished_at", nullable = false)
    private Instant finishedAt;

    /**
     * @param conversationId 所屬的對話
     * @param question       使用者的問題
     * @param promptVersion  這一輪用的提示詞版本
     * @param askedAt        提問時間
     */
    public AssistantTurn(Long conversationId, String question, String promptVersion, Instant askedAt) {
        this.conversationId = conversationId;
        this.question = question;
        this.promptVersion = promptVersion;
        this.askedAt = askedAt;
        this.toolCallsJson = "[]";
    }

    /**
     * 記下這一輪呼叫過的工具；成功或失敗都記，事後查得到 AI 當時看到什麼
     *
     * @param toolCallsJson 工具、參數與結果
     */
    public void recordToolCalls(String toolCallsJson) {
        requireUnfinished();
        this.toolCallsJson = toolCallsJson;
    }

    /**
     * 記下 AI 的回應；之後檢查不通過時仍保留，方便事後查原因
     *
     * @param answerJson       AI 的輸出
     * @param model            實際的模型名稱
     * @param promptTokens     輸入用掉的 token
     * @param completionTokens 輸出用掉的 token
     */
    public void recordAiResponse(String answerJson, String model, Integer promptTokens, Integer completionTokens) {
        requireUnfinished();
        this.answerJson = answerJson;
        this.model = model;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
    }

    /**
     * AI 的回答通過檢查
     *
     * @param sourceReferencesJson 回答引用到的來源
     * @param finishedAt           完成時間
     */
    public void complete(String sourceReferencesJson, Instant finishedAt) {
        requireUnfinished();
        this.status = AssistantTurnStatus.COMPLETED;
        this.sourceReferencesJson = sourceReferencesJson;
        this.finishedAt = finishedAt;
    }

    /**
     * 這一輪失敗；已經記下的 AI 回應與工具紀錄不清掉
     *
     * @param reason       失敗原因
     * @param errorMessage 可以直接顯示給使用者的訊息
     * @param finishedAt   失敗時間
     */
    public void fail(AiFailureReason reason, String errorMessage, Instant finishedAt) {
        requireUnfinished();
        this.status = AssistantTurnStatus.FAILED;
        this.failureReason = reason;
        //訊息可能帶著 AI 編出來的來源編號，太長就截斷，避免存檔失敗
        this.errorMessage = errorMessage.length() > ERROR_MESSAGE_LENGTH
                ? errorMessage.substring(0, ERROR_MESSAGE_LENGTH)
                : errorMessage;
        this.finishedAt = finishedAt;
    }

    public boolean isCompleted() {
        return status == AssistantTurnStatus.COMPLETED;
    }

    private void requireUnfinished() {
        if (status != null) {
            throw new IllegalStateException("這一輪問答已經結束，不能再更新：" + id);
        }
    }
}
