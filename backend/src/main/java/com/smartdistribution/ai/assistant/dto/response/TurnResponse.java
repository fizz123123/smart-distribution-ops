package com.smartdistribution.ai.assistant.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.smartdistribution.ai.assistant.entity.AssistantTurnStatus;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.common.source.SourceReference;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 對話裡的一輪問答；FAILED 時回答、來源、建議追問都是空的，errorMessage 可以直接顯示
 */
public record TurnResponse(
        Long id,
        AssistantTurnStatus status,
        String question,
        String answer,
        List<SourceReference> sourceReferences, //回答引用到的來源，前端依類型組成站內連結
        List<String> followUpQuestions,
        List<ToolCall> toolCalls, //這一輪 AI 查了哪些資料，依呼叫順序
        AiFailureReason failureReason,
        String errorMessage,
        String model,
        String promptVersion,
        Instant askedAt,
        Instant finishedAt
) {

    /**
     * 一次工具呼叫：給畫面顯示「AI 查了哪些資料」；完整的工具結果只存在資料表
     * 存起來的紀錄還有工具結果，從資料表讀回來時略過
     *
     * @param tool      工具的中文名稱，例如「應收與逾期」
     * @param arguments 參數名稱 → 值，例如「客戶」→「CUSTOMER:12」
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolCall(
            String tool,
            Map<String, String> arguments
    ) {
    }
}
