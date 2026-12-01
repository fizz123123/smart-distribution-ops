package com.smartdistribution.ai.assistant.mapper;

import com.smartdistribution.ai.assistant.dto.response.ConversationListItemResponse;
import com.smartdistribution.ai.assistant.dto.response.ConversationResponse;
import com.smartdistribution.ai.assistant.dto.response.TurnResponse;
import com.smartdistribution.ai.assistant.entity.AssistantConversation;
import com.smartdistribution.ai.assistant.entity.AssistantTurn;
import com.smartdistribution.ai.assistant.output.AssistantAnswer;
import com.smartdistribution.ai.assistant.tool.AssistantTurnContext.ToolCallRecord;
import com.smartdistribution.ai.common.source.SourceReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * 對話紀錄 → API 回應；存在資料庫的 JSON 在這裡轉回物件
 */
@Component
@RequiredArgsConstructor
public class AssistantMapper {

    //失敗的一輪：回答、來源、建議追問都是空的
    private static final AssistantAnswer NO_ANSWER = new AssistantAnswer(null, List.of(), List.of());

    private final JsonMapper jsonMapper;

    /**
     * @param conversation 對話
     * @param turns        對話裡的每一輪，依提問順序
     * @return 對話與所有問答
     */
    public ConversationResponse toConversation(AssistantConversation conversation, List<AssistantTurn> turns) {
        return new ConversationResponse(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getLastAskedAt(),
                turns.stream().map(this::toTurn).toList()
        );
    }

    /**
     * @param conversation 對話
     * @return 清單的一筆，不含問答
     */
    public ConversationListItemResponse toListItem(AssistantConversation conversation) {
        return new ConversationListItemResponse(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getLastAskedAt()
        );
    }

    /**
     * @param turn 一輪問答
     * @return FAILED 時即使有能解析的回答也不回傳，避免前端當成正式回答顯示
     */
    public TurnResponse toTurn(AssistantTurn turn) {
        AssistantAnswer answer = turn.isCompleted()
                ? jsonMapper.readValue(turn.getAnswerJson(), AssistantAnswer.class)
                : NO_ANSWER;
        List<SourceReference> sources = turn.isCompleted()
                ? jsonMapper.readValue(turn.getSourceReferencesJson(), new TypeReference<>() {
                })
                : List.of();
        //資料表存的是完整紀錄（含工具結果），回應只列工具與參數
        List<ToolCallRecord> records = jsonMapper.readValue(turn.getToolCallsJson(), new TypeReference<>() {
        });
        List<TurnResponse.ToolCall> toolCalls = records.stream()
                .map(record -> new TurnResponse.ToolCall(record.tool(), record.arguments()))
                .toList();

        return new TurnResponse(
                turn.getId(),
                turn.getStatus(),
                turn.getQuestion(),
                answer.answer(),
                sources,
                answer.followUpQuestions(),
                toolCalls,
                turn.getFailureReason(),
                turn.getErrorMessage(),
                turn.getModel(),
                turn.getPromptVersion(),
                turn.getAskedAt(),
                turn.getFinishedAt()
        );
    }
}
