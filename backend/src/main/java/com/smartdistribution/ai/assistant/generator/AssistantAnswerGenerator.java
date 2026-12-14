package com.smartdistribution.ai.assistant.generator;

import com.smartdistribution.ai.assistant.entity.AssistantTurn;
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
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/**
 * 營運助理唯一直接碰 ChatClient 的類別：系統提示詞、工具、前文與結構化輸出都在這裡設定
 * 一問一答是同步的：工具在發問者的請求執行緒執行，既有服務的權限檢查直接生效
 */
@Component
public class AssistantAnswerGenerator {

    //提示詞的版本，存進每一輪的紀錄；改了提示詞檔或輸出欄位的說明（@JsonPropertyDescription）就要改這個值
    public static final String PROMPT_VERSION = "v3";

    //前文只放最近 10 輪：追問通常只回頭看前幾輪，太長的前文只會多花 token
    private static final int HISTORY_TURNS = 10;

    private final ChatClient chatClient;
    private final Resource systemPrompt;

    /**
     * 注入的 builder 已經套好所有 AI 功能共用的設定（AiConfig），這裡再加上工具
     *
     * @param builder         Spring AI 自動設定的 builder，每次注入都是新的一個
     * @param systemPrompt    系統提示詞檔；帶著今天的日期當參數，每一輪設定一次
     * @param reasoningEffort 營運助理的 reasoning_effort；有些模型在 Chat Completions 不接受「工具＋推理」
     */
    public AssistantAnswerGenerator(
            ChatClient.Builder builder,
            AnalyticsTools analyticsTools,
            SalesSourceTools salesSourceTools,
            LookupTools lookupTools,
            @Value("classpath:prompts/assistant-system.st") Resource systemPrompt,
            @Value("${app.ai.assistant.reasoning-effort}") String reasoningEffort
    ) {
        this.chatClient = builder
                .defaultTools(analyticsTools, salesSourceTools, lookupTools)
                //只覆寫 reasoning_effort：ChatClient 以全域設定為底，只疊上有值的欄位，模型與輸出上限不變
                .defaultOptions(OpenAiChatOptions.builder().reasoningEffort(reasoningEffort))
                .build();
        this.systemPrompt = systemPrompt;
    }

    /**
     * 回答一個問題；模型自己決定要呼叫哪些工具，最後依 AssistantAnswer 的結構回答
     *
     * @param previousTurns 這段對話前幾輪的紀錄，依提問順序；成功的那幾輪放進前文，讓模型看得懂追問
     * @param question      使用者的問題
     * @param today         今天，模型用它把「這個月」換算成日期
     * @param turn          這一輪的狀態，透過 ToolContext 交給工具；不會送給模型
     * @return 轉好的回答與模型、整輪的 token 數
     * @throws AiCallException 呼叫失敗是 AI_CALL_FAILED；回應不是合格的 JSON 是 AI_OUTPUT_INVALID
     */
    public AiCallResult<AssistantAnswer> answer(
            List<AssistantTurn> previousTurns,
            String question,
            LocalDate today,
            AssistantTurnContext turn
    ) {
        ResponseEntity<ChatResponse, AssistantAnswer> response;
        try {
            //提示詞的順序：系統提示詞、前文、這次的問題
            response = chatClient.prompt()
                    .system(system -> system.text(systemPrompt, StandardCharsets.UTF_8).param("today", today))
                    .messages(historyOf(previousTurns))
                    .user(question)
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

    //前文直接用存好的紀錄組成，不另外保存一份對話記憶；失敗的那幾輪使用者沒看到回答，不放進去
    //回答放 AI 輸出的 JSON 原文：裡面有引用過的代號，追問「那他的應收呢？」時模型可以直接沿用
    private static List<Message> historyOf(List<AssistantTurn> previousTurns) {
        List<AssistantTurn> completed = previousTurns.stream()
                .filter(AssistantTurn::isCompleted)
                .toList();

        return completed.stream()
                .skip(Math.max(0, completed.size() - HISTORY_TURNS))
                .flatMap(previous -> Stream.<Message>of(
                        new UserMessage(previous.getQuestion()),
                        new AssistantMessage(previous.getAnswerJson())
                ))
                .toList();
    }
}
