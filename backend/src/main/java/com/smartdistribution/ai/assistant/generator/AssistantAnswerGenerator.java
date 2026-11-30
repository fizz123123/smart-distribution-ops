package com.smartdistribution.ai.assistant.generator;

import com.smartdistribution.ai.assistant.output.AssistantAnswer;
import com.smartdistribution.ai.assistant.tool.AnalyticsTools;
import com.smartdistribution.ai.assistant.tool.AssistantTurnContext;
import com.smartdistribution.ai.assistant.tool.LookupTools;
import com.smartdistribution.ai.assistant.tool.SalesSourceTools;
import com.smartdistribution.ai.common.call.AiCallException;
import com.smartdistribution.ai.common.call.AiCallResult;
import com.smartdistribution.ai.common.call.AiFailureReason;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 營運助理唯一直接碰 ChatClient 的類別：系統提示詞、工具、對話記憶與結構化輸出都在這裡設定
 * 一問一答是同步的：工具在發問者的請求執行緒執行，既有服務的權限檢查直接生效
 */
@Component
public class AssistantAnswerGenerator {

    //提示詞的版本，存進每一輪的紀錄；改了提示詞檔或輸出欄位的說明（@JsonPropertyDescription）就要改這個值
    public static final String PROMPT_VERSION = "v1";

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final Resource systemPrompt;

    /**
     * 注入的 builder 已經套好所有 AI 功能共用的設定（AiConfig），這裡再加上工具與對話記憶
     *
     * @param builder      Spring AI 自動設定的 builder，每次注入都是新的一個
     * @param chatMemory   Spring AI 自動設定的對話記憶：記憶體版，保留每段對話最近 20 則訊息
     * @param systemPrompt 系統提示詞檔；帶著今天的日期當參數，每一輪設定一次
     */
    public AssistantAnswerGenerator(
            ChatClient.Builder builder,
            ChatMemory chatMemory,
            AnalyticsTools analyticsTools,
            SalesSourceTools salesSourceTools,
            LookupTools lookupTools,
            @Value("classpath:prompts/assistant-system.st") Resource systemPrompt
    ) {
        //記憶的 advisor 包在工具迴圈外面：只記問題和最後的回答，工具的呼叫與結果不進記憶
        this.chatClient = builder
                .defaultTools(analyticsTools, salesSourceTools, lookupTools)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
        this.chatMemory = chatMemory;
        this.systemPrompt = systemPrompt;
    }

    /**
     * 回答一個問題；模型自己決定要呼叫哪些工具，最後依 AssistantAnswer 的結構回答
     *
     * @param conversationId 對話 ID，對話記憶用它找前幾輪的問答
     * @param question       使用者的問題
     * @param today          今天，模型用它把「這個月」換算成日期
     * @param turn           這一輪的狀態，透過 ToolContext 交給工具；不會送給模型
     * @return 轉好的回答與模型、整輪的 token 數
     * @throws AiCallException 呼叫失敗是 AI_CALL_FAILED；回應不是合格的 JSON 是 AI_OUTPUT_INVALID
     */
    public AiCallResult<AssistantAnswer> answer(
            Long conversationId,
            String question,
            LocalDate today,
            AssistantTurnContext turn
    ) {
        ResponseEntity<ChatResponse, AssistantAnswer> response;
        try {
            response = chatClient.prompt()
                    .system(system -> system.text(systemPrompt, StandardCharsets.UTF_8).param("today", today))
                    .user(question)
                    .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, conversationId.toString()))
                    .toolContext(turn.toToolContext())
                    .call()
                    .responseEntity(AssistantAnswer.class, spec -> spec.useProviderStructuredOutput());
        } catch (JacksonException exception) {
            //回應轉不成 AssistantAnswer，例如輸出被截斷
            throw new AiCallException(AiFailureReason.AI_OUTPUT_INVALID, exception);
        } catch (RuntimeException exception) {
            //逾時、連線失敗、OpenAI 回錯誤；SDK 已經依設定重試過
            throw new AiCallException(AiFailureReason.AI_CALL_FAILED, exception);
        }

        if (response.entity() == null) {
            //模型拒絕回答或回應是空的
            throw new AiCallException(AiFailureReason.AI_OUTPUT_INVALID);
        }
        return AiCallResult.of(response.response(), response.entity());
    }

    /**
     * 把失敗的這一輪從對話記憶拿掉
     * 記憶在呼叫模型前就先存了問題、成功後再存回答；失敗的回答使用者沒看到，留著會讓模型以為說過，
     * 不合法的來源編號也可能在下一輪被照抄
     *
     * @param conversationId 對話 ID
     */
    public void forgetLastTurn(Long conversationId) {
        String id = conversationId.toString();
        List<Message> messages = chatMemory.get(id);

        int lastQuestion = -1;
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i) instanceof UserMessage) {
                lastQuestion = i;
            }
        }
        if (lastQuestion < 0) {
            return;
        }

        List<Message> kept = List.copyOf(messages.subList(0, lastQuestion));
        chatMemory.clear(id);
        if (!kept.isEmpty()) {
            chatMemory.add(id, kept);
        }
    }
}
