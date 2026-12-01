package com.smartdistribution.ai.assistant.service;

import com.smartdistribution.ai.assistant.dto.request.AskQuestionRequest;
import com.smartdistribution.ai.assistant.dto.response.ConversationListItemResponse;
import com.smartdistribution.ai.assistant.dto.response.ConversationResponse;
import com.smartdistribution.ai.assistant.dto.response.TurnResponse;
import com.smartdistribution.shared.web.response.PageResponse;
import org.springframework.data.domain.Pageable;

/**
 * 營運助理：用一句話提問，AI 呼叫唯讀工具查資料後回答；同一段對話可以追問
 * 一問一答是同步的，工具用發問者的權限查資料
 */
public interface AssistantService {

    /**
     * 開始一段新對話並回答第一個問題
     *
     * @param request 問題
     * @return 新的對話，含第一輪；AI 失敗時那一輪是 FAILED，對話照樣建立
     */
    ConversationResponse startConversation(AskQuestionRequest request);

    /**
     * 在自己的對話裡追問；AI 記得這段對話最近 10 輪的問答
     *
     * @param conversationId 對話 ID；別人的對話回 404
     * @param request        問題
     * @return 這一輪；AI 失敗時是 FAILED，對話可以繼續問
     */
    TurnResponse ask(Long conversationId, AskQuestionRequest request);

    /**
     * @param pageable 分頁與排序，排序已經過白名單檢查
     * @return 自己的對話，不含問答
     */
    PageResponse<ConversationListItemResponse> findConversations(Pageable pageable);

    /**
     * @param conversationId 對話 ID；別人的對話回 404，不透露那段對話存在
     * @return 對話與所有問答，依提問順序
     */
    ConversationResponse findConversation(Long conversationId);
}
