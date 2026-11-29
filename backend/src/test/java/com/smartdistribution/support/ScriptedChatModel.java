package com.smartdistribution.support;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.StructuredOutputChatOptions;

import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * 測試用的 AI 模型：不連線 OpenAI，依測試事先排好的順序回應或丟出例外
 * 同時記下每次收到的提示詞，讓測試檢查送給 AI 的內容
 */
public class ScriptedChatModel implements ChatModel {

    public static final String MODEL_NAME = "test-model";

    private final Deque<Supplier<String>> replies = new ConcurrentLinkedDeque<>();
    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();

    /**
     * 下一次呼叫回傳這段文字，通常是一段 JSON
     *
     * @param content AI 回傳的內容
     */
    public void replyWith(String content) {
        replies.add(() -> content);
    }

    /**
     * 下一次呼叫丟出這個例外，模擬逾時、金鑰錯誤等呼叫失敗
     *
     * @param exception 要丟出的例外
     */
    public void failWith(RuntimeException exception) {
        replies.add(() -> {
            throw exception;
        });
    }

    /**
     * 目前為止收到的提示詞，依呼叫順序
     *
     * @return 提示詞清單
     */
    public List<Prompt> prompts() {
        return List.copyOf(prompts);
    }

    public void clear() {
        replies.clear();
        prompts.clear();
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);

        Supplier<String> reply = replies.poll();
        if (reply == null) {
            throw new IllegalStateException("測試沒有先設定 AI 要回什麼，請先呼叫 replyWith 或 failWith");
        }

        ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                .model(MODEL_NAME)
                .usage(new DefaultUsage(100, 50))
                .build();

        return new ChatResponse(List.of(new Generation(new AssistantMessage(reply.get()))), metadata);
    }

    //和 OpenAI 一樣支援原生 Structured Output：ChatClient 會把 JSON Schema 放進選項，而不是附加在提示詞後面
    @Override
    public ChatOptions getOptions() {
        return StructuredOutputChatOptions.builder()
                .model(MODEL_NAME)
                .build();
    }
}
