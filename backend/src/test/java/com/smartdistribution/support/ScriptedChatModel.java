package com.smartdistribution.support;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * 測試用的 AI 模型：不連線 OpenAI，依測試事先排好的順序回應或丟出例外
 * 同時記下每次收到的提示詞，讓測試檢查送給 AI 的內容
 */
public class ScriptedChatModel implements ChatModel {

    public static final String MODEL_NAME = "test-model";

    private final Deque<Supplier<AssistantMessage>> replies = new ConcurrentLinkedDeque<>();
    private final AtomicInteger toolCallIds = new AtomicInteger();
    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();

    /**
     * 下一次呼叫回傳這段文字，通常是一段 JSON
     *
     * @param content AI 回傳的內容
     */
    public void replyWith(String content) {
        replies.add(() -> new AssistantMessage(content));
    }

    /**
     * 下一次呼叫回「要呼叫這個工具」；Spring AI 會真的執行工具，把結果接回對話後再呼叫一次模型
     *
     * @param toolName      工具名稱，也就是 @Tool 方法的名稱
     * @param argumentsJson 模型帶的參數，例如 {"customerRefId": "CUSTOMER:12"}
     */
    public void replyWithToolCall(String toolName, String argumentsJson) {
        replies.add(() -> AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "call-" + toolCallIds.incrementAndGet(),
                        "function",
                        toolName,
                        argumentsJson
                )))
                .build());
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

        Supplier<AssistantMessage> reply = replies.poll();
        if (reply == null) {
            throw new IllegalStateException("測試沒有先設定 AI 要回什麼，請先呼叫 replyWith 或 failWith");
        }

        ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                .model(MODEL_NAME)
                .usage(new DefaultUsage(100, 50))
                .build();

        return new ChatResponse(List.of(new Generation(reply.get())), metadata);
    }

    //用 OpenAI 的選項：同時支援工具與原生 Structured Output，ChatClient 才會把工具定義與 JSON Schema 放進選項
    //Spring AI 核心套件裡沒有同時實作兩者的選項類別
    @Override
    public ChatOptions getOptions() {
        return OpenAiChatOptions.builder()
                .model(MODEL_NAME)
                .build();
    }
}
