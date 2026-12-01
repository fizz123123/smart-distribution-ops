package com.smartdistribution.ai.common.call;

import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * 一次 AI 呼叫拿回來的東西：轉好的輸出，加上要存進紀錄的模型與 token 數
 *
 * @param output           轉好的輸出
 * @param model            OpenAI 實際回應的模型名稱，可能比設定的多出版本日期
 * @param promptTokens     輸入用掉的 token
 * @param completionTokens 輸出用掉的 token，含推理
 */
public record AiCallResult<T>(
        T output,
        String model,
        Integer promptTokens,
        Integer completionTokens
) {

    /**
     * @param response Spring AI 的完整回應
     * @param output   從回應轉好的輸出
     * @return 呼叫結果
     */
    public static <T> AiCallResult<T> of(ChatResponse response, T output) {
        ChatResponseMetadata metadata = response.getMetadata();
        Usage usage = metadata.getUsage();

        return new AiCallResult<>(
                output,
                metadata.getModel(),
                usage.getPromptTokens(),
                usage.getCompletionTokens()
        );
    }
}
