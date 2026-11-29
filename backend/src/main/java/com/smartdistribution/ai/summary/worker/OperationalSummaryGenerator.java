package com.smartdistribution.ai.summary.worker;

import com.smartdistribution.ai.common.call.AiCallException;
import com.smartdistribution.ai.common.call.AiCallResult;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.summary.output.OperationalSummaryOutput;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

import java.nio.charset.StandardCharsets;

/**
 * 唯一直接碰 ChatClient 的類別：送出輸入、拿回輸出、記下模型與 token
 * 測試時換掉的是底下的 ChatModel，這個類別照樣執行
 */
@Component
public class OperationalSummaryGenerator {

    //提示詞的版本，和模型一起存進每筆紀錄；改了提示詞檔就要改這個值
    public static final String PROMPT_VERSION = "v1";

    private final ChatClient chatClient;

    /**
     * 注入的 builder 已經套好所有功能共用的設定（AiConfig），這裡再放摘要自己的系統提示詞
     *
     * @param builder      Spring AI 自動設定的 builder，每次注入都是新的一個
     * @param systemPrompt 系統提示詞檔
     */
    public OperationalSummaryGenerator(
            ChatClient.Builder builder,
            @Value("classpath:prompts/operational-summary-system.st") Resource systemPrompt
    ) {
        this.chatClient = builder
                .defaultSystem(systemPrompt, StandardCharsets.UTF_8)
                .build();
    }

    /**
     * 呼叫 AI 產生摘要；用原生 Structured Output，由 OpenAI 保證輸出符合 OperationalSummaryOutput 的結構
     *
     * @param inputJson 給 AI 的輸入，原樣放在使用者訊息
     * @return 轉好的輸出與模型、token 數
     * @throws AiCallException 呼叫失敗是 AI_CALL_FAILED；回應不是合格的 JSON 是 AI_OUTPUT_INVALID
     */
    public AiCallResult<OperationalSummaryOutput> generate(String inputJson) {
        ResponseEntity<ChatResponse, OperationalSummaryOutput> response;
        try {
            response = chatClient.prompt()
                    .user(inputJson)
                    .call()
                    .responseEntity(OperationalSummaryOutput.class, spec -> spec.useProviderStructuredOutput());
        } catch (JacksonException exception) {
            //回應轉不成 OperationalSummaryOutput，例如輸出被截斷
            throw new AiCallException(AiFailureReason.AI_OUTPUT_INVALID, exception);
        } catch (RuntimeException exception) {
            //逾時、連線失敗、OpenAI 回錯誤；SDK 已經依設定重試過
            throw new AiCallException(AiFailureReason.AI_CALL_FAILED, exception);
        }

        if (response.response() == null || response.entity() == null) {
            //模型拒絕回答或回應是空的
            throw new AiCallException(AiFailureReason.AI_OUTPUT_INVALID);
        }
        return AiCallResult.of(response.response(), response.entity());
    }
}
