package com.smartdistribution.ai.assistant;

import com.smartdistribution.ai.assistant.generator.AssistantAnswerGenerator;
import com.smartdistribution.ai.assistant.output.AssistantAnswer;
import com.smartdistribution.ai.assistant.tool.ToolErrorProcessor;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.masterdata.customer.entity.Customer;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.sales.SalesOrderTestSupport;
import com.smartdistribution.support.ScriptedChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 營運助理：工具查資料後回答、來源只能來自查到的資料、追問時前文有前幾輪的問答、失敗的一輪存紀錄但不放進前文、權限
 * AI 由 ScriptedChatModel 扮演；它要求呼叫的工具會真的執行，查的是測試資料庫
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistantApiIntegrationTest extends SalesOrderTestSupport {

    private static final String BASE_URL = "/api/v1/ai/assistant/conversations";

    @Autowired
    private ScriptedChatModel chatModel;

    @Autowired
    private JsonMapper jsonMapper;

    @BeforeEach
    void clearChatModel() {
        chatModel.clear();
    }

    //比父類別刪除測試帳號更早執行，所以還找得到測試帳號的對話
    @AfterEach
    void deleteConversations() {
        jdbcTemplate.update(
                """
                DELETE assistant_turn FROM ai_assistant_turn assistant_turn
                JOIN ai_assistant_conversation conversation ON conversation.id = assistant_turn.conversation_id
                JOIN app_user ON app_user.id = conversation.user_id
                WHERE app_user.email LIKE ?
                """,
                "%" + TEST_EMAIL_SUFFIX
        );
        jdbcTemplate.update(
                """
                DELETE FROM ai_assistant_conversation
                WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE ?)
                """,
                "%" + TEST_EMAIL_SUFFIX
        );
    }

    @Test
    void answersWithToolsAndCitesOnlyWhatToolsFound() throws Exception {
        String manager = login(createUser("manager", "MANAGER"));
        Customer customer = createActiveCustomer(PaymentTerm.DUE_0);
        String customerCode = customer.getCustomerCode();
        //模型先找客戶、再查應收，最後引用找到的客戶回答
        chatModel.replyWithToolCall("findCustomers", arguments("keyword", customer.getName()));
        chatModel.replyWithToolCall("getReceivableAnalysis", arguments("customerCode", customerCode));
        chatModel.replyWith(answer("這個客戶目前沒有逾期應收。", customerCode));

        MvcResult started = start(manager, "這個客戶有逾期應收嗎？")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("這個客戶有逾期應收嗎？"))
                .andExpect(jsonPath("$.turns.length()").value(1))
                .andExpect(jsonPath("$.turns[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.turns[0].answer").value("這個客戶目前沒有逾期應收。"))
                //只列出實際引用到的來源，前端依類型與 ID 組連結
                .andExpect(jsonPath("$.turns[0].sourceReferences.length()").value(1))
                .andExpect(jsonPath("$.turns[0].sourceReferences[0].refId").value(customerCode))
                .andExpect(jsonPath("$.turns[0].sourceReferences[0].name").value(customer.getName()))
                .andExpect(jsonPath("$.turns[0].followUpQuestions[0]").value("最近有哪些出貨？"))
                //這一輪查了哪些資料
                .andExpect(jsonPath("$.turns[0].toolCalls.length()").value(2))
                .andExpect(jsonPath("$.turns[0].toolCalls[0].tool").value("依名稱找客戶"))
                .andExpect(jsonPath("$.turns[0].toolCalls[1].tool").value("應收與逾期"))
                .andExpect(jsonPath("$.turns[0].toolCalls[1].arguments['客戶']").value(customerCode))
                .andExpect(jsonPath("$.turns[0].model").value(ScriptedChatModel.MODEL_NAME))
                .andExpect(jsonPath("$.turns[0].promptVersion").value(AssistantAnswerGenerator.PROMPT_VERSION))
                .andReturn();

        //系統提示詞帶著今天的日期；工具的結果接回對話後才請模型回答
        Prompt lastPrompt = chatModel.prompts().getLast();
        assertThat(lastPrompt.getSystemMessage().getText()).contains("今天是 " + LocalDate.now(TAIPEI));
        assertThat(toolResponsesOf(lastPrompt)).anyMatch(response -> response.contains("應收總額"));

        //工具和 reasoning_effort 不能同時用：營運助理只覆寫 reasoning_effort，模型仍沿用全域設定
        OpenAiChatOptions options = (OpenAiChatOptions) chatModel.prompts().getFirst().getOptions();
        assertThat(options.getReasoningEffort()).isEqualTo("none");
        assertThat(options.getModel()).isEqualTo(ScriptedChatModel.MODEL_NAME);

        //完整的工具結果只存在紀錄裡，不放進回應
        String toolCallsJson = jdbcTemplate.queryForObject(
                "SELECT tool_calls_json FROM ai_assistant_turn WHERE id = ?",
                String.class,
                readLong(started, "$.turns[0].id")
        );
        assertThat(toolCallsJson).contains("應收總額");
    }

    @Test
    void followUpRemembersThePreviousTurnAndCanCiteItsSources() throws Exception {
        String manager = login(createUser("manager", "MANAGER"));
        Customer customer = createActiveCustomer(PaymentTerm.DUE_0);
        String customerCode = customer.getCustomerCode();
        chatModel.replyWithToolCall("findCustomers", arguments("keyword", customer.getName()));
        chatModel.replyWith(answer("找到這個客戶。", customerCode));
        Long conversationId = readLong(start(manager, "幫我找這個客戶").andReturn(), "$.id");

        //追問時沒有再查工具，引用上一輪引用過的客戶也算合法
        chatModel.replyWith(answer("他目前沒有交易降溫。", customerCode));
        ask(manager, conversationId, "那他最近怎麼樣？")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.sourceReferences[0].refId").value(customerCode));

        //前文是上一輪的問答：問題，以及 AI 輸出的 JSON 原文（含引用過的客戶代碼）
        Prompt followUp = chatModel.prompts().getLast();
        assertThat(userMessagesOf(followUp)).containsExactly("幫我找這個客戶", "那他最近怎麼樣？");
        assertThat(assistantMessagesOf(followUp))
                .singleElement()
                .satisfies(previousAnswer -> assertThat(previousAnswer).contains("找到這個客戶。", customerCode));

        getConversation(manager, conversationId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns.length()").value(2))
                .andExpect(jsonPath("$.turns[1].question").value("那他最近怎麼樣？"));
    }

    @Test
    void failedTurnsAreSavedButLeftOutOfTheHistory() throws Exception {
        String manager = login(createUser("manager", "MANAGER"));

        //引用了沒有查過的來源：整輪不採用，回答不回傳，AI 的回應仍記下來
        chatModel.replyWith(answer("某個客戶有逾期。", "CUS-999999999"));
        MvcResult started = start(manager, "誰有逾期？")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.turns[0].status").value("FAILED"))
                .andExpect(jsonPath("$.turns[0].failureReason").value("AI_SOURCE_INVALID"))
                .andExpect(jsonPath("$.turns[0].errorMessage").value(containsString("CUS-999999999")))
                .andExpect(jsonPath("$.turns[0].answer").doesNotExist())
                .andExpect(jsonPath("$.turns[0].sourceReferences").isEmpty())
                .andExpect(jsonPath("$.turns[0].model").value(ScriptedChatModel.MODEL_NAME))
                .andReturn();
        Long conversationId = readLong(started, "$.id");

        //回應不是 JSON
        chatModel.replyWith("抱歉，我無法回答");
        ask(manager, conversationId, "再試一次")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.failureReason").value("AI_OUTPUT_INVALID"));

        //呼叫失敗，例如逾時
        chatModel.failWith(new IllegalStateException("模擬逾時"));
        ask(manager, conversationId, "再試一次")
                .andExpect(jsonPath("$.failureReason").value("AI_CALL_FAILED"))
                .andExpect(jsonPath("$.errorMessage").value(AiFailureReason.AI_CALL_FAILED.getMessage()));

        //失敗的幾輪使用者沒看到回答，不放進前文：下一輪模型只看得到這次的問題
        chatModel.replyWith(answer("目前沒有逾期應收。"));
        ask(manager, conversationId, "有逾期應收嗎？").andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(userMessagesOf(chatModel.prompts().getLast())).containsExactly("有逾期應收嗎？");

        //紀錄照存
        getConversation(manager, conversationId).andExpect(jsonPath("$.turns.length()").value(4));
    }

    @Test
    void toolsQueryWithTheAskersPermissions() throws Exception {
        String financeManager = login(createUser("finance-manager", "FINANCE_MANAGER"));
        //財務主管看不到接單與營收：工具被分析服務擋下，模型收到中文的拒絕訊息，這一輪照樣完成
        chatModel.replyWithToolCall("getSalesAnalysis", "{}");
        chatModel.replyWith(answer("你的帳號看不到接單與營收的資料。"));

        start(financeManager, "這個月營收如何？")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.turns[0].status").value("COMPLETED"))
                //被擋下的工具沒有查到資料，不列在查過的資料裡
                .andExpect(jsonPath("$.turns[0].toolCalls").isEmpty());
        assertThat(toolResponsesOf(chatModel.prompts().getLast()))
                .anyMatch(response -> response.contains(ToolErrorProcessor.ACCESS_DENIED));
    }

    @Test
    void onlyManagersCanAskAndOnlyTheOwnerCanSeeAConversation() throws Exception {
        String salesManager = login(createUser("sales-manager", "SALES_MANAGER"));
        String manager = login(createUser("manager", "MANAGER"));
        chatModel.replyWith(answer("目前沒有需要特別注意的事。"));
        Long conversationId = readLong(start(salesManager, "最近有什麼要注意的？").andReturn(), "$.id");

        //別人的對話回 404，不透露那段對話存在；營運主管也一樣
        getConversation(manager, conversationId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AI_CONVERSATION_NOT_FOUND"));
        ask(manager, conversationId, "追問").andExpect(status().isNotFound());

        //清單只有自己的對話
        mockMvc.perform(get(BASE_URL).header("Authorization", bearer(salesManager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(conversationId))
                .andExpect(jsonPath("$.content[0].title").value("最近有什麼要注意的？"));
        mockMvc.perform(get(BASE_URL).header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.content").isEmpty());

        //倉管主管、業務不能用
        start(login(createUser("warehouse-manager", "WAREHOUSE_MANAGER")), "你好")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        start(login(createUser("sales", "SALES")), "你好").andExpect(status().isForbidden());

        //問題空白或超過 500 字
        start(manager, " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        start(manager, "問".repeat(501)).andExpect(status().isBadRequest());
    }

    // ===== 工具 =====

    private ResultActions start(String token, String question) throws Exception {
        return mockMvc.perform(post(BASE_URL)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("question", question))));
    }

    private ResultActions ask(String token, Long conversationId, String question) throws Exception {
        return mockMvc.perform(post(BASE_URL + "/{conversationId}/turns", conversationId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("question", question))));
    }

    private ResultActions getConversation(String token, Long conversationId) throws Exception {
        return mockMvc.perform(get(BASE_URL + "/{conversationId}", conversationId)
                .header("Authorization", bearer(token)));
    }

    //模型要求呼叫工具時帶的參數
    private String arguments(String name, String value) {
        return jsonMapper.writeValueAsString(Map.of(name, value));
    }

    //模型最後的回答
    private String answer(String text, String... sourceReferenceIds) {
        return jsonMapper.writeValueAsString(new AssistantAnswer(
                text,
                List.of(sourceReferenceIds),
                List.of("最近有哪些出貨？")
        ));
    }

    private static List<String> toolResponsesOf(Prompt prompt) {
        return prompt.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .flatMap(message -> message.getResponses().stream())
                .map(ToolResponseMessage.ToolResponse::responseData)
                .toList();
    }

    private static List<String> userMessagesOf(Prompt prompt) {
        return prompt.getInstructions().stream()
                .filter(UserMessage.class::isInstance)
                .map(Message::getText)
                .toList();
    }

    private static List<String> assistantMessagesOf(Prompt prompt) {
        return prompt.getInstructions().stream()
                .filter(AssistantMessage.class::isInstance)
                .map(Message::getText)
                .toList();
    }
}
