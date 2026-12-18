package com.smartdistribution.ai.summary;

import com.jayway.jsonpath.JsonPath;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.ai.summary.repository.OperationalSummaryRepository;
import com.smartdistribution.ai.summary.worker.InterruptedSummaryCleaner;
import com.smartdistribution.ai.summary.worker.OperationalSummaryGenerator;
import com.smartdistribution.analytics.cooling.service.CoolingAnalyticsService;
import com.smartdistribution.analytics.receivable.service.ReceivableAnalyticsService;
import com.smartdistribution.analytics.sales.service.SalesAnalyticsService;
import com.smartdistribution.analytics.shortage.service.ShortageAnalyticsService;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.masterdata.customer.entity.Customer;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.sales.SalesOrderTestSupport;
import com.smartdistribution.support.ScriptedChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.StructuredOutputChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AI 營運摘要：背景產生與輸入快照、來源與輸出檢查、依分析權限決定區塊、誰看得到哪份摘要
 * AI 由 ScriptedChatModel 扮演；測試的執行緒池是同步的，POST 回來時背景工作已經做完
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OperationalSummaryApiIntegrationTest extends SalesOrderTestSupport {

    private static final String BASE_URL = "/api/v1/ai/operational-summaries";

    @Autowired
    private ScriptedChatModel chatModel;

    @Autowired
    private OperationalSummaryRepository operationalSummaryRepository;

    @Autowired
    private InterruptedSummaryCleaner interruptedSummaryCleaner;

    //Spy 保留真實的分析邏輯，只多記錄有沒有被呼叫，用來驗證沒有權限的數字連查都不查
    @MockitoSpyBean
    private SalesAnalyticsService salesAnalyticsService;

    @MockitoSpyBean
    private ShortageAnalyticsService shortageAnalyticsService;

    @MockitoSpyBean
    private CoolingAnalyticsService coolingAnalyticsService;

    @MockitoSpyBean
    private ReceivableAnalyticsService receivableAnalyticsService;

    @BeforeEach
    void clearChatModel() {
        chatModel.clear();
    }

    //比父類別刪除測試帳號更早執行，所以還找得到測試帳號產生的摘要
    @AfterEach
    void deleteSummaries() {
        jdbcTemplate.update(
                """
                DELETE FROM ai_operational_summary
                WHERE requested_by IN (SELECT id FROM app_user WHERE email LIKE ?)
                """,
                "%" + TEST_EMAIL_SUFFIX
        );
    }

    @Test
    void generatesInBackgroundWithCheckedSourcesAndInputSnapshot() throws Exception {
        String manager = login(createUser("manager", "MANAGER"));
        Customer customer = createActiveCustomer(PaymentTerm.DUE_0);
        //AI 用客戶代碼引用客戶
        String customerCode = customer.getCustomerCode();
        chatModel.replyWith(output(customerCode));

        //POST 回 202 與產生中的摘要；營運主管包含四個區塊
        MvcResult created = generate(manager, "{\"customerId\": %d}".formatted(customer.getId()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("GENERATING"))
                .andExpect(jsonPath("$.sections.length()").value(4))
                .andExpect(jsonPath("$.filters.customerId").value(customer.getId()))
                .andExpect(jsonPath("$.executiveSummary").doesNotExist())
                .andReturn();
        Long summaryId = readLong(created, "$.id");

        MvcResult completed = getSummary(manager, summaryId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.executiveSummary").value("本期營收下降，建議先處理逾期應收。整體出貨正常。"))
                .andExpect(jsonPath("$.risks[0].severity").value("HIGH"))
                .andExpect(jsonPath("$.recommendedActions[0].ownerRole").value("FINANCE"))
                .andExpect(jsonPath("$.dataLimitations[0]").value("本期還沒結束"))
                //只列出實際引用到的來源，前端依類型與 ID 組連結
                .andExpect(jsonPath("$.sourceReferences.length()").value(1))
                .andExpect(jsonPath("$.sourceReferences[0].refId").value(customerCode))
                .andExpect(jsonPath("$.sourceReferences[0].type").value("CUSTOMER"))
                .andExpect(jsonPath("$.sourceReferences[0].id").value(customer.getId()))
                .andExpect(jsonPath("$.sourceReferences[0].name").value(customer.getName()))
                .andExpect(jsonPath("$.model").value(ScriptedChatModel.MODEL_NAME))
                .andExpect(jsonPath("$.promptVersion").value(OperationalSummaryGenerator.PROMPT_VERSION))
                .andExpect(jsonPath("$.requestedBy.name").value("manager"))
                .andExpect(jsonPath("$.finishedAt").isNotEmpty())
                .andExpect(jsonPath("$.input['包含的區塊'].length()").value(4))
                .andExpect(jsonPath("$.input['篩選條件']['只看這個客戶']['代碼']").value(customerCode))
                .andExpect(jsonPath("$.input['篩選條件']['只看這個客戶']['名稱']").value(customer.getName()))
                //來源清單另外存，不在送給 AI 的輸入裡
                .andExpect(jsonPath("$.input['可引用的來源']").doesNotExist())
                .andReturn();

        //輸入快照的數字和同條件的儀表板相同
        MvcResult receivables = mockMvc.perform(get("/api/v1/analytics/receivables")
                        .header("Authorization", bearer(manager))
                        .param("customerId", customer.getId().toString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(readDecimal(completed, "$.input['應收與逾期']['應收總額']"))
                .isEqualByComparingTo(readDecimal(receivables, "$.summary.totalAmount"));

        //系統提示詞來自提示詞檔；輸入放在使用者訊息；schema 交給模型的原生 Structured Output
        Prompt prompt = chatModel.prompts().getFirst();
        assertThat(prompt.getSystemMessage().getText()).contains("營運分析助理");
        assertThat(prompt.getUserMessage().getText()).contains("\"包含的區塊\"", customerCode);
        assertThat(((StructuredOutputChatOptions) prompt.getOptions()).getOutputSchema())
                .contains("recommendedActions", "ownerRole");
        //營運助理的 reasoning_effort 覆寫不影響營運摘要
        assertThat(((OpenAiChatOptions) prompt.getOptions()).getReasoningEffort()).isNotEqualTo("none");
    }

    @Test
    void unknownFilterTargetIsRejected() throws Exception {
        String manager = login(createUser("manager", "MANAGER"));

        //篩選的客戶與料號要讀出代碼與名稱給 AI 引用，找不到就不產生
        generate(manager, "{\"customerId\": %d}".formatted(Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
        generate(manager, "{\"companyItemId\": %d}".formatted(Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_NOT_FOUND"));
    }

    @Test
    void unusableAiResponsesAreSavedAsFailed() throws Exception {
        String manager = login(createUser("manager", "MANAGER"));

        //引用了這次輸入沒有的來源：整份不採用，分析項目不回傳
        chatModel.replyWith(output("CUS-999999999"));
        Long invalidSource = readLong(generate(manager, "{}").andReturn(), "$.id");
        getSummary(manager, invalidSource)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("AI_SOURCE_INVALID"))
                .andExpect(jsonPath("$.errorMessage").value(containsString("CUS-999999999")))
                .andExpect(jsonPath("$.executiveSummary").doesNotExist())
                .andExpect(jsonPath("$.risks").isEmpty())
                .andExpect(jsonPath("$.sourceReferences").isEmpty())
                //AI 的回應仍記下來，方便事後查原因
                .andExpect(jsonPath("$.model").value(ScriptedChatModel.MODEL_NAME));

        //回應不是 JSON
        chatModel.replyWith("抱歉，我無法回答");
        Long notJson = readLong(generate(manager, "{}").andReturn(), "$.id");
        getSummary(manager, notJson)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("AI_OUTPUT_INVALID"));

        //呼叫失敗，例如逾時
        chatModel.failWith(new IllegalStateException("模擬逾時"));
        Long callFailed = readLong(generate(manager, "{}").andReturn(), "$.id");
        getSummary(manager, callFailed)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("AI_CALL_FAILED"))
                .andExpect(jsonPath("$.errorMessage").value("AI 服務暫時無法使用，請稍後再產生一次。"))
                .andExpect(jsonPath("$.model").doesNotExist());

        //失敗不影響儀表板
        mockMvc.perform(get("/api/v1/analytics/overview").header("Authorization", bearer(manager)))
                .andExpect(status().isOk());
    }

    @Test
    void sectionsFollowAnalyticsPermissions() throws Exception {
        assertSections(login(createUser("sales-manager", "SALES_MANAGER")), "SALES", "SHORTAGE", "CUSTOMER_COOLING");
        assertSections(login(createUser("purchasing-manager", "PURCHASING_MANAGER")), "SHORTAGE");
        assertSections(login(createUser("finance-manager", "FINANCE_MANAGER")), "RECEIVABLE");

        //沒有包含的區塊不會送給 AI
        String financeInput = chatModel.prompts().getLast().getUserMessage().getText();
        assertThat(JsonPath.<Object>read(financeInput, "$['接單與營收']")).isNull();
        assertThat(JsonPath.<Object>read(financeInput, "$['應收與逾期']")).isNotNull();

        //倉管主管、業務沒有產生權限
        generate(login(createUser("warehouse-manager", "WAREHOUSE_MANAGER")), "{}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        generate(login(createUser("sales", "SALES")), "{}").andExpect(status().isForbidden());

        //期間規則和儀表板相同
        generate(login(createUser("manager", "MANAGER")), "{\"from\": \"2026-11-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ANALYTICS_PERIOD_INVALID"));
    }

    @Test
    void analyticsOutsidePermissionsAreNeverQueried() throws Exception {
        //財務主管只能看應收：其他區塊不是查完再拿掉，而是根本不查
        assertSections(login(createUser("finance-only", "FINANCE_MANAGER")), "RECEIVABLE");

        verify(receivableAnalyticsService).findReceivableAnalysis(any(), any());
        verify(salesAnalyticsService, never()).findSalesAnalysis(any(), any(), any(), any(), any());
        verify(shortageAnalyticsService, never()).findShortageAnalysis(any());
        verify(coolingAnalyticsService, never()).findCoolingAnalysis(any(), any(), any(), any(), any());

        //沒有產生權限：在進入服務前就被擋下，不查任何分析，也不呼叫 AI
        clearInvocations(salesAnalyticsService, shortageAnalyticsService, coolingAnalyticsService,
                receivableAnalyticsService);
        chatModel.clear();

        generate(login(createUser("no-summary", "WAREHOUSE_MANAGER")), "{}")
                .andExpect(status().isForbidden());

        verifyNoInteractions(salesAnalyticsService, shortageAnalyticsService, coolingAnalyticsService,
                receivableAnalyticsService);
        assertThat(chatModel.prompts()).isEmpty();
    }

    @Test
    void onlyRequesterAndManagerCanSeeSummary() throws Exception {
        String salesManager = login(createUser("sales-manager", "SALES_MANAGER"));
        String financeManager = login(createUser("finance-manager", "FINANCE_MANAGER"));
        String manager = login(createUser("manager", "MANAGER"));
        chatModel.replyWith(output());
        Long summaryId = readLong(generate(salesManager, "{}").andReturn(), "$.id");

        //別人的摘要回 404，不透露那筆存在；否則財務主管會看到自己沒權限的接單資料
        getSummary(financeManager, summaryId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AI_SUMMARY_NOT_FOUND"));
        getSummary(manager, summaryId).andExpect(status().isOk());
        getSummary(salesManager, Long.MAX_VALUE).andExpect(status().isNotFound());

        //清單：自己的新到舊；營運主管看得到全部
        List<Number> salesManagerIds = listIds(salesManager);
        assertThat(salesManagerIds).extracting(Number::longValue).containsExactly(summaryId);
        assertThat(listIds(financeManager)).isEmpty();
        assertThat(listIds(manager)).extracting(Number::longValue).contains(summaryId);

        mockMvc.perform(get(BASE_URL).header("Authorization", bearer(salesManager)))
                .andExpect(jsonPath("$.content[0].headline").value("本期營收下降，建議先處理逾期應收。"))
                .andExpect(jsonPath("$.content[0].requestedBy.name").value("sales-manager"))
                .andExpect(jsonPath("$.content[0].input").doesNotExist());
    }

    @Test
    void onlyOneGeneratingSummaryPerUser() throws Exception {
        AppUser busyUser = createUser("manager", "MANAGER");
        String busy = login(busyUser);
        String other = login(createUser("manager", "MANAGER"));
        OperationalSummary generating = operationalSummaryRepository.save(generatingSummary(busyUser.getId()));

        generate(busy, "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AI_SUMMARY_IN_PROGRESS"));

        //別人的產生中摘要不影響自己
        chatModel.replyWith(output());
        generate(other, "{}").andExpect(status().isAccepted());

        //產生中的摘要也查得到，前端靠它輪詢
        getSummary(busy, generating.getId())
                .andExpect(jsonPath("$.status").value("GENERATING"))
                .andExpect(jsonPath("$.finishedAt").doesNotExist());
    }

    @Test
    void summariesLeftGeneratingAreFailedOnStartup() {
        AppUser user = createUser("manager", "MANAGER");
        OperationalSummary interrupted = operationalSummaryRepository.save(generatingSummary(user.getId()));
        OperationalSummary completed = generatingSummary(user.getId());
        completed.complete(Instant.now(clock));
        completed = operationalSummaryRepository.save(completed);

        interruptedSummaryCleaner.failInterruptedSummaries();

        OperationalSummary afterInterrupted = operationalSummaryRepository.findById(interrupted.getId()).orElseThrow();
        assertThat(afterInterrupted.getStatus()).isEqualTo(OperationalSummaryStatus.FAILED);
        assertThat(afterInterrupted.getFailureReason()).isEqualTo(AiFailureReason.INTERRUPTED);
        assertThat(operationalSummaryRepository.findById(completed.getId()).orElseThrow().getStatus())
                .isEqualTo(OperationalSummaryStatus.COMPLETED);
    }

    // ===== 工具 =====

    private ResultActions generate(String token, String body) throws Exception {
        return mockMvc.perform(post(BASE_URL)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions getSummary(String token, Long summaryId) throws Exception {
        return mockMvc.perform(get(BASE_URL + "/{summaryId}", summaryId).header("Authorization", bearer(token)));
    }

    private List<Number> listIds(String token) throws Exception {
        MvcResult result = mockMvc.perform(get(BASE_URL).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.content[*].id");
    }

    private void assertSections(String token, String... expected) throws Exception {
        chatModel.replyWith(output());
        MvcResult result = generate(token, "{}")
                .andExpect(status().isAccepted())
                .andReturn();

        List<String> sections = JsonPath.read(result.getResponse().getContentAsString(), "$.sections");
        assertThat(sections).containsExactly(expected);
    }

    private BigDecimal readDecimal(MvcResult result, String path) throws Exception {
        Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
        return new BigDecimal(value.toString());
    }

    //直接存一筆產生中的摘要，模擬背景還沒做完或應用程式中途重啟
    private OperationalSummary generatingSummary(Long requestedBy) {
        LocalDate today = LocalDate.now(clock);
        return new OperationalSummary(
                today.withDayOfMonth(1),
                today,
                today.withDayOfMonth(1).minusMonths(1),
                today.minusMonths(1),
                null,
                null,
                null,
                List.of(SummarySection.values()),
                "{}",
                "[]",
                "v1",
                requestedBy,
                Instant.now(clock)
        );
    }

    //AI 的回應：一個風險、一個建議行動，都引用指定的來源
    private static String output(String... refIds) {
        String refs = Arrays.stream(refIds)
                .map(refId -> "\"" + refId + "\"")
                .collect(Collectors.joining(", "));

        return """
                {
                  "executiveSummary": "本期營收下降，建議先處理逾期應收。整體出貨正常。",
                  "importantChanges": [],
                  "risks": [
                    {
                      "title": "逾期應收增加",
                      "description": "有兩筆應收已經逾期。",
                      "severity": "HIGH",
                      "evidence": "逾期 2 筆",
                      "sourceReferenceIds": [%s]
                    }
                  ],
                  "possibleCauses": [],
                  "recommendedActions": [
                    {
                      "title": "催收逾期帳款",
                      "description": "先聯絡逾期金額最高的客戶。",
                      "severity": "HIGH",
                      "evidence": "逾期 2 筆",
                      "sourceReferenceIds": [%s],
                      "ownerRole": "FINANCE"
                    }
                  ],
                  "dataLimitations": ["本期還沒結束"]
                }
                """.formatted(refs, refs);
    }
}
