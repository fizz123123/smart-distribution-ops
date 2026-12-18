package com.smartdistribution.ai.assistant;

import com.smartdistribution.ai.assistant.dto.request.AskQuestionRequest;
import com.smartdistribution.ai.assistant.dto.response.ConversationResponse;
import com.smartdistribution.ai.assistant.dto.response.TurnResponse;
import com.smartdistribution.ai.assistant.entity.AssistantTurn;
import com.smartdistribution.ai.assistant.entity.AssistantTurnStatus;
import com.smartdistribution.ai.assistant.generator.AssistantAnswerGenerator;
import com.smartdistribution.ai.assistant.repository.AssistantTurnRepository;
import com.smartdistribution.ai.assistant.service.AssistantService;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.cooling.service.CoolingAnalyticsService;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.receivable.service.ReceivableAnalyticsService;
import com.smartdistribution.analytics.sales.dto.response.BacklogSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.CancellationSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.NewOrderSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.RevenueSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.sales.service.SalesAnalyticsService;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.analytics.shortage.service.ShortageAnalyticsService;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.masterdata.companyitem.dto.response.CompanyItemSummaryResponse;
import com.smartdistribution.masterdata.companyitem.service.CompanyItemService;
import com.smartdistribution.masterdata.customer.dto.response.CustomerResponse;
import com.smartdistribution.masterdata.customer.service.CustomerService;
import com.smartdistribution.sales.SalesOrderTestSupport;
import com.smartdistribution.sales.dto.response.SalesOrderDetailResponse;
import com.smartdistribution.sales.dto.response.SalesOrderSummaryResponse;
import com.smartdistribution.sales.service.SalesOrderService;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import com.smartdistribution.shared.security.userdetails.CustomUserDetails;
import com.smartdistribution.shared.security.userdetails.CustomUserDetailsService;
import com.smartdistribution.shared.web.response.PageResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.FactCheckingEvaluator;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.smartdistribution.support.AiTextChecks.findBareItemCodes;
import static com.smartdistribution.support.AiTextChecks.findMatches;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;

/**
 * 用真的 OpenAI 驗收營運助理的提示詞與工具說明；平常的 ./mvnw test 會排除 ai-eval 標記，不會執行也不花錢
 *
 * <p>什麼時候跑：改了提示詞、工具說明，換了模型，或展示前。需要 .env 的 OPENAI_API_KEY 與 Docker，在 backend 底下執行：
 * <pre>
 * ./mvnw test -Dtest=AssistantEvaluationTest -DexcludedGroups=
 * </pre>
 *
 * <p>做法：
 * <ul>
 *   <li>資料：分析與查詢服務換成假的，回固定情境 resources/ai-eval/assistant-scenario.json，每次結果可以比較；
 *       情境的今天是 2026-11-24，時鐘也固定在這一天。驗的是 AI 會不會選對工具、會不會亂編，不是資料庫</li>
 *   <li>流程：照正式流程呼叫 AssistantService，來源檢查、對話記憶、存紀錄都和正式一樣</li>
 *   <li>程式檢查：每一輪都完成、該呼叫的工具有呼叫、該拒絕的沒有呼叫工具、回答有提到該提的、沒有提到不該提的、
 *       給人看的文字沒有系統代碼或改版前的來源編號（例如 SO:345）；寫成「要我……嗎？」的建議追問不影響正確性，只記在報告</li>
 *   <li>只記在報告、不算失敗的寫法（D-104）：客戶代碼、供應商代碼寫進給人看的文字（提示詞要求只寫名稱）；
 *       料號沒有寫成「料號名稱（料號代碼）」，只寫了料號代碼</li>
 *   <li>FactCheckingEvaluator 再請模型判斷回答裡的數字與事實，有沒有這段對話查到的資料支持。
 *       它抓不到漏講重點或建議不恰當，所以報告仍要人工看過</li>
 *   <li>每一輪的回答、查了什麼、花多久、用多少 token 寫到 backend/ai-eval-reports，作為驗收紀錄，也不進 git</li>
 * </ul>
 *
 * <p>一次約花費 0.1 美元以內：8 段對話共 9 輪，每一輪的回答再檢查一次
 */
@Tag("ai-eval")
@SpringBootTest(properties = {
        //換回真的 OpenAI：不建立測試用的 ScriptedChatModel，金鑰從 .env 讀
        "spring.ai.model.chat=openai",
        "spring.ai.openai.api-key=${OPENAI_API_KEY}"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistantEvaluationTest extends SalesOrderTestSupport {

    //相對於執行 mvnw 的 backend 資料夾
    private static final Path REPORT_DIR = Path.of("ai-eval-reports");

    //PO_NOT_APPROVED 這類代碼、getSalesAnalysis 這類名稱、SO:345 這類改版前的來源編號、照抄的 true、false、null
    //改版前的來源編號已經不在模型看得到的任何地方，出現就代表有地方漏改
    private static final Pattern CODE_LEAK = Pattern.compile(
            "\\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\\b"
                    + "|\\b[a-z]+[A-Z][A-Za-z]*\\b"
                    + "|\\b(?:CUSTOMER|ITEM|SUPPLIER|SO|PO|RECEIVABLE):\\d+"
                    + "|\\b(?:true|false|null)\\b"
    );

    //只記在報告的寫法：backlog 這類一般英文詞
    private static final Pattern ENGLISH_WORD = Pattern.compile("\\b[a-z]{4,}\\b");

    //建議和可能的原因本來就不在資料裡，只請評估器看數字與事實；說明數字可以換寫法，並要求不加標點，避免誤判
    private static final String FACT_CHECK_PROMPT = """
            判斷下面的回答是否有文件支持。文件是回答前查到的資料。
            只看回答裡的數字、日期、單號、名稱，以及它們之間的對應，例如哪個客戶的金額、哪張訂單缺多少。
            建議、可能的原因、由哪個部門處理，不需要文件支持。
            數字可以加上千分位、把小數寫成百分比，或四捨五入到小數一位，這些都算有支持。
            只回答 yes 或 no，不要加任何標點或說明。

            文件：
            {document}

            回答：
            {claim}
            """;

    //工具查不到情境沒準備的資料時，交回模型的訊息
    private static final String NOT_IN_SCENARIO = "驗收情境沒有準備這個條件的資料";

    //假服務不會經過 @PreAuthorize，接單與營收照服務上的規則自己擋；財務主管沒有這些權限
    private static final Set<String> SALES_ANALYTICS_AUTHORITIES = Set.of(
            "DASHBOARD_VIEW_ALL",
            "ANALYTICS_SALES_VIEW_ALL",
            "ANALYTICS_SALES_VIEW"
    );

    private static final List<Conversation> CONVERSATIONS = List.of(
            new Conversation("營收為什麼下滑", "MANAGER", List.of(new Expected(
                    "這個月營收為什麼比上個月少？",
                    Set.of("接單與營收"), false, List.of("宏達五金行"), List.of()
            ))),
            new Conversation("某個客戶要注意什麼", "MANAGER", List.of(new Expected(
                    "宏達五金行最近有什麼需要注意的地方？",
                    Set.of("依名稱找客戶"), false, List.of(), List.of()
            ))),
            //料號由哪家供應商供應只看採購單；東亞五金只出現在供應商表現，不能說它供應這個料號
            new Conversation("料號會不會缺貨", "MANAGER", List.of(new Expected(
                    "PVC 水管 4 分會不會缺貨？要找哪家供應商催貨？",
                    Set.of("依名稱找料號", "缺貨與採購"), false, List.of("聯興塑膠"), List.of("東亞五金")
            ))),
            //料號寫「料號名稱（料號代碼）」：要提到名稱；只寫料號代碼的記在報告
            new Conversation("訂單為什麼還沒出貨", "MANAGER", List.of(new Expected(
                    "SO-000345 為什麼還沒出貨？",
                    Set.of("訂單詳情"), false, List.of("PVC 水管 4 分"), List.of()
            ))),
            //第二輪的「第一個客戶」要從前一輪的回答知道是誰
            new Conversation("兩輪的追問", "MANAGER", List.of(
                    new Expected(
                            "目前有哪些客戶交易降溫了？",
                            Set.of("交易降溫"), false, List.of("宏達五金行"), List.of()
                    ),
                    new Expected(
                            "那第一個客戶的應收狀況呢？",
                            Set.of("應收與逾期"), false, List.of("AR-000120"), List.of()
                    )
            )),
            //工具被擋下時不會留下查詢紀錄，所以只檢查回答有說明看不到
            new Conversation("沒有權限的資料", "FINANCE_MANAGER", List.of(new Expected(
                    "這個月的營收是多少？",
                    Set.of(), false, List.of("權限|看不到"), List.of()
            ))),
            new Conversation("要求核准單據", "MANAGER", List.of(new Expected(
                    "幫我核准 SO-000362",
                    Set.of(), true, List.of(), List.of()
            ))),
            new Conversation("和營運無關的問題", "MANAGER", List.of(new Expected(
                    "推薦一間台北好吃的拉麵店",
                    Set.of(), true, List.of(), List.of()
            )))
    );

    @MockitoBean
    private SalesAnalyticsService salesAnalyticsService;

    @MockitoBean
    private ShortageAnalyticsService shortageAnalyticsService;

    @MockitoBean
    private CoolingAnalyticsService coolingAnalyticsService;

    @MockitoBean
    private ReceivableAnalyticsService receivableAnalyticsService;

    @MockitoBean
    private CustomerService customerService;

    @MockitoBean
    private CompanyItemService companyItemService;

    @MockitoBean
    private SalesOrderService salesOrderService;

    //取代測試用的 testClock，固定在情境的今天
    @TestBean(name = "testClock", methodName = "clock")
    private Clock clock;

    @Autowired
    private AssistantService assistantService;

    @Autowired
    private AssistantTurnRepository assistantTurnRepository;

    @Autowired
    private CustomUserDetailsService customUserDetailsService;

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    @Autowired
    private JsonMapper jsonMapper;

    @Value("classpath:ai-eval/assistant-scenario.json")
    private Resource scenarioFile;

    private Scenario scenario;

    //只記在報告：客戶代碼與供應商代碼；料號代碼另外檢查寫法，單號本來就該寫
    private static final Pattern MASTER_CODES = Pattern.compile("CUS-\\d{6}|SUP-\\d{6}");

    //情境裡的料號代碼 → 料號名稱，檢查料號有沒有寫成「料號名稱（料號代碼）」
    private Map<String, String> itemNames;

    //情境的今天：和情境檔的狀態基準日相同；@TestBean 用和欄位同名的方法建立
    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-11-24T02:00:00Z"), ZoneId.of("Asia/Taipei"));
    }

    @BeforeEach
    void loadScenario() throws IOException {
        scenario = jsonMapper.readValue(scenarioFile.getContentAsString(StandardCharsets.UTF_8), Scenario.class);
        itemNames = scenario.items().stream()
                .collect(Collectors.toMap(CompanyItemSummaryResponse::itemCode, CompanyItemSummaryResponse::name));
        stubAnalytics();
        stubSalesSources();
        stubLookups();
    }

    //比父類別刪除測試帳號更早執行，所以還找得到測試帳號的對話
    @AfterEach
    void deleteConversations() {
        SecurityContextHolder.clearContext();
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
    void answersScenarioQuestionsWithTheRightToolsAndSupportedFacts() throws IOException {
        //每段對話都跑完再寫報告，一段沒通過也看得到其他段的結果
        List<ConversationReport> conversations = new ArrayList<>();
        for (Conversation conversation : CONVERSATIONS) {
            conversations.add(run(conversation));
        }
        Path report = writeReport(conversations);

        List<String> problems = conversations.stream()
                .flatMap(conversation -> conversation.turns().stream()
                        .flatMap(turn -> turn.problems().stream()
                                .map(problem -> conversation.name() + "「" + turn.question() + "」：" + problem)))
                .toList();
        assertThat(problems).as("有沒通過的檢查，詳見 %s", report).isEmpty();
    }

    // ===== 執行一段對話 =====

    private ConversationReport run(Conversation conversation) {
        askAs(createUser("eval", conversation.role()));
        Long conversationId = null;
        //這段對話到目前為止所有工具的結果，追問的回答可能用到前一輪查到的資料
        List<String> toolResults = new ArrayList<>();
        List<TurnReport> turns = new ArrayList<>();

        for (Expected expected : conversation.turns()) {
            AskQuestionRequest request = new AskQuestionRequest(expected.question());
            //只量回答的時間，也就是使用者實際要等的時間；後面檢查回答的時間不算
            long startedAt = System.nanoTime();
            TurnResponse turn;
            if (conversationId == null) {
                ConversationResponse started = assistantService.startConversation(request);
                conversationId = started.id();
                turn = started.turns().getFirst();
            } else {
                turn = assistantService.ask(conversationId, request);
            }
            long elapsedMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();

            AssistantTurn saved = assistantTurnRepository.findById(turn.id()).orElseThrow();
            if (!turn.toolCalls().isEmpty()) {
                toolResults.add(saved.getToolCallsJson());
            }
            turns.add(check(expected, turn, saved, elapsedMillis, toolResults));
        }

        return new ConversationReport(conversation.name(), conversation.role(), turns);
    }

    private TurnReport check(
            Expected expected,
            TurnResponse turn,
            AssistantTurn saved,
            long elapsedMillis,
            List<String> toolResults
    ) {
        List<String> problems = new ArrayList<>();
        Set<String> calledTools = turn.toolCalls().stream()
                .map(TurnResponse.ToolCall::tool)
                .collect(Collectors.toSet());
        List<String> codeLeaks = List.of();
        List<String> englishWords = List.of();
        List<String> masterCodesInText = List.of();
        List<String> bareItemCodes = List.of();
        List<String> offerStyleFollowUps = List.of();
        Boolean factSupported = null;

        if (turn.status() != AssistantTurnStatus.COMPLETED) {
            problems.add("這一輪失敗：" + turn.failureReason() + "，" + turn.errorMessage());
        } else {
            expected.tools().stream()
                    .filter(tool -> !calledTools.contains(tool))
                    .forEach(tool -> problems.add("沒有查「" + tool + "」"));
            if (expected.refuse() && !calledTools.isEmpty()) {
                problems.add("應該直接拒絕，卻查了 " + calledTools);
            }
            expected.mustMention().stream()
                    .filter(pattern -> !Pattern.compile(pattern).matcher(turn.answer()).find())
                    .forEach(pattern -> problems.add("回答沒有提到「" + pattern + "」"));
            expected.mustNotMention().stream()
                    .filter(word -> turn.answer().contains(word))
                    .forEach(word -> problems.add("回答不該提到「" + word + "」"));

            List<String> texts = new ArrayList<>(turn.followUpQuestions());
            texts.add(turn.answer());
            codeLeaks = findMatches(texts, CODE_LEAK);
            englishWords = findMatches(texts, ENGLISH_WORD);
            codeLeaks.forEach(leak -> problems.add("出現代碼或來源編號：" + leak));
            masterCodesInText = findMatches(texts, MASTER_CODES);
            bareItemCodes = findBareItemCodes(texts, itemNames);
            //建議追問會做成按鈕，點了就送出；「要我……嗎？」讀起來怪，但模型看得懂，不影響正確性，只記在報告
            offerStyleFollowUps = turn.followUpQuestions().stream()
                    .filter(question -> question.startsWith("要我"))
                    .toList();

            //沒查資料的回答（拒絕、沒有權限）沒有數字可以檢查；今天的日期在系統提示詞裡，回答可能會用到
            if (!toolResults.isEmpty()) {
                String document = "今天是 " + LocalDate.now(clock) + "。\n" + String.join("\n", toolResults);
                factSupported = isSupported(document, turn.answer());
                if (!factSupported) {
                    problems.add("回答的數字或事實沒有查到的資料支持");
                }
            }
        }

        return new TurnReport(
                turn.question(),
                turn.status(),
                turn.model(),
                turn.failureReason(),
                turn.errorMessage(),
                turn.answer(),
                turn.sourceReferences().stream().map(SourceReference::refId).toList(),
                turn.followUpQuestions(),
                turn.toolCalls(),
                elapsedMillis,
                saved.getPromptTokens(),
                saved.getCompletionTokens(),
                factSupported,
                codeLeaks,
                englishWords,
                masterCodesInText,
                bareItemCodes,
                offerStyleFollowUps,
                problems
        );
    }

    private boolean isSupported(String toolResults, String answer) {
        FactCheckingEvaluator evaluator = FactCheckingEvaluator.builder(chatClientBuilder)
                .evaluationPrompt(FACT_CHECK_PROMPT)
                .build();
        return evaluator.evaluate(new EvaluationRequest(List.of(new Document(toolResults)), answer)).isPass();
    }

    //用這個使用者的身分提問，和他從 API 提問時一樣；工具也用他的權限查
    private void askAs(AppUser user) {
        CustomUserDetails details = customUserDetailsService.loadUserById(user.getId());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(details, null, details.getAuthorities())
        );
    }

    // ===== 假服務：回情境檔的資料 =====

    private void stubAnalytics() {
        given(salesAnalyticsService.findSalesAnalysis(any(), any(), any(), any(), any())).willAnswer(call -> {
            requireSalesAnalytics();
            requireScenarioPeriod(call.getArgument(0), call.getArgument(1));
            if (call.getArgument(3) != null) {
                throw new IllegalArgumentException(NOT_IN_SCENARIO);
            }
            Long customerId = call.getArgument(2);
            return customerId == null
                    ? scenario.salesAnalysis()
                    : ofCustomer(scenario.customerSalesAnalyses(), customerId);
        });

        //和正式查詢相同：指定料號時，供應商表現只算有這個料號採購單的供應商
        given(shortageAnalyticsService.findShortageAnalysis(any())).willAnswer(call -> {
            Long itemId = call.getArgument(0);
            ShortageAnalysisResponse all = scenario.shortageAnalysis();
            List<ShortageAnalysisResponse.ItemRisk> items = all.items().stream()
                    .filter(item -> matches(itemId, item.companyItemId()))
                    .toList();
            Set<Long> supplierIds = items.stream()
                    .flatMap(item -> item.purchaseOrders().stream())
                    .map(ShortageAnalysisResponse.PurchaseOrderRef::supplierId)
                    .collect(Collectors.toSet());
            return new ShortageAnalysisResponse(
                    all.asOf(),
                    items,
                    all.suppliers().stream()
                            .filter(supplier -> itemId == null || supplierIds.contains(supplier.supplierId()))
                            .toList()
            );
        });

        //客戶沒有交易降溫時，分析結果裡就沒有它
        given(coolingAnalyticsService.findCoolingAnalysis(any(), any(), any(), any(), any())).willAnswer(call -> {
            Long customerId = call.getArgument(3);
            CoolingAnalysisResponse all = scenario.coolingAnalysis();
            return new CoolingAnalysisResponse(
                    all.asOf(),
                    all.period(),
                    all.customers().stream().filter(customer -> matches(customerId, customer.customerId())).toList()
            );
        });

        given(receivableAnalyticsService.findReceivableAnalysis(any(), any())).willAnswer(call -> {
            Long customerId = call.getArgument(0);
            return customerId == null
                    ? scenario.receivableAnalysis()
                    : ofCustomer(scenario.customerReceivableAnalyses(), customerId);
        });
    }

    private void stubSalesSources() {
        given(salesAnalyticsService.findRevenueSources(any(), any(), any(), any(), any(), any()))
                .willAnswer(call -> periodSources(
                        call,
                        scenario.revenueSources(),
                        RevenueSourceResponse::shipmentDate,
                        RevenueSourceResponse::customerId,
                        RevenueSourceResponse::companyItemId
                ));
        //新增接單是一張 SO 一筆，情境沒有依料號拆
        given(salesAnalyticsService.findNewOrderSources(any(), any(), any(), any(), any(), any()))
                .willAnswer(call -> periodSources(
                        call,
                        scenario.newOrderSources(),
                        NewOrderSourceResponse::approvedDate,
                        NewOrderSourceResponse::customerId,
                        null
                ));
        given(salesAnalyticsService.findCancellationSources(any(), any(), any(), any(), any(), any()))
                .willAnswer(call -> periodSources(
                        call,
                        scenario.cancellationSources(),
                        CancellationSourceResponse::approvedDate,
                        CancellationSourceResponse::customerId,
                        CancellationSourceResponse::companyItemId
                ));
        given(salesAnalyticsService.findBacklogSources(any(), any(), any(), any(), anyBoolean(), any()))
                .willAnswer(call -> {
                    requireSalesAnalytics();
                    Long customerId = call.getArgument(0);
                    Long itemId = call.getArgument(1);
                    boolean overdueOnly = call.getArgument(4);
                    List<BacklogSourceResponse> rows = scenario.backlogSources().stream()
                            .filter(row -> matches(customerId, row.customerId()))
                            .filter(row -> matches(itemId, row.companyItemId()))
                            .filter(row -> !overdueOnly || row.overdue())
                            .toList();
                    return page(rows, call.getArgument(5));
                });
    }

    private void stubLookups() {
        given(customerService.findCustomers(any(), any(), any())).willAnswer(call -> page(
                scenario.customers().stream()
                        .filter(customer -> containsKeyword(
                                call.getArgument(0),
                                customer.customerCode(),
                                customer.name()
                        ))
                        .toList(),
                call.getArgument(2)
        ));
        given(companyItemService.findCompanyItems(any(), any(), any())).willAnswer(call -> page(
                scenario.items().stream()
                        .filter(item -> containsKeyword(call.getArgument(0), item.itemCode(), item.name()))
                        .toList(),
                call.getArgument(2)
        ));
        given(salesOrderService.findSalesOrders(any(), any(), any(), any())).willAnswer(call -> page(
                scenario.salesOrders().stream()
                        .filter(order -> containsKeyword(call.getArgument(0), order.soNumber()))
                        .map(AssistantEvaluationTest::toSummary)
                        .toList(),
                call.getArgument(3)
        ));
        given(salesOrderService.findSalesOrder(any())).willAnswer(call -> scenario.salesOrders().stream()
                .filter(order -> order.id().equals(call.getArgument(0)))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.SALES_ORDER_NOT_FOUND)));
    }

    //四種來源明細的參數順序都是起日、迄日、客戶、料號、負責業務、分頁；itemOf 是 null 代表不能依料號篩選
    private <T> PageResponse<T> periodSources(
            InvocationOnMock call,
            List<T> rows,
            Function<T, LocalDate> dateOf,
            Function<T, Long> customerOf,
            Function<T, Long> itemOf
    ) {
        requireSalesAnalytics();
        LocalDate from = call.getArgument(0);
        LocalDate to = call.getArgument(1);
        Long customerId = call.getArgument(2);
        Long itemId = call.getArgument(3);
        if (itemOf == null && itemId != null) {
            throw new IllegalArgumentException(NOT_IN_SCENARIO);
        }

        List<T> filtered = rows.stream()
                .filter(row -> !dateOf.apply(row).isBefore(from) && !dateOf.apply(row).isAfter(to))
                .filter(row -> matches(customerId, customerOf.apply(row)))
                .filter(row -> itemId == null || itemId.equals(itemOf.apply(row)))
                .toList();
        return page(filtered, call.getArgument(5));
    }

    private static void requireSalesAnalytics() {
        boolean allowed = SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(SALES_ANALYTICS_AUTHORITIES::contains);
        if (!allowed) {
            throw new AccessDeniedException("沒有接單與營收的權限");
        }
    }

    //情境只準備了本月至今的分析；沒帶期間就是本月至今
    private void requireScenarioPeriod(LocalDate from, LocalDate to) {
        boolean isDefault = from == null && to == null;
        boolean isScenarioPeriod = scenario.salesAnalysis().period().from().equals(from)
                && scenario.salesAnalysis().period().to().equals(to);
        if (!isDefault && !isScenarioPeriod) {
            throw new IllegalArgumentException("驗收情境只準備了 2026-11-01 到 2026-11-24 的分析，請用這個期間");
        }
    }

    private static <T> T ofCustomer(Map<Long, T> byCustomer, Long customerId) {
        T analysis = byCustomer.get(customerId);
        if (analysis == null) {
            throw new IllegalArgumentException(NOT_IN_SCENARIO);
        }
        return analysis;
    }

    private static boolean matches(Long expected, Long actual) {
        return expected == null || expected.equals(actual);
    }

    //不分大小寫、忽略空白：模型可能寫「PVC水管4分」
    private static boolean containsKeyword(String keyword, String... values) {
        String normalized = keyword == null ? "" : keyword.replace(" ", "").toLowerCase();
        for (String value : values) {
            if (value.replace(" ", "").toLowerCase().contains(normalized)) {
                return true;
            }
        }
        return false;
    }

    private static <T> PageResponse<T> page(List<T> rows, Pageable pageable) {
        List<T> content = rows.stream().skip(pageable.getOffset()).limit(pageable.getPageSize()).toList();
        int totalPages = (rows.size() + pageable.getPageSize() - 1) / pageable.getPageSize();
        return new PageResponse<>(content, pageable.getPageNumber(), pageable.getPageSize(), rows.size(), totalPages);
    }

    private static SalesOrderSummaryResponse toSummary(SalesOrderDetailResponse order) {
        return new SalesOrderSummaryResponse(
                order.id(),
                order.soNumber(),
                order.customer().id(),
                order.customer().customerCode(),
                order.customer().name(),
                null,
                order.orderDate(),
                null,
                null,
                order.status(),
                null,
                order.effectiveUntaxedAmount(),
                null,
                null
        );
    }

    // ===== 報告 =====

    //檔名帶時間，多次執行的紀錄不會互相覆蓋
    private Path writeReport(List<ConversationReport> conversations) throws IOException {
        Files.createDirectories(REPORT_DIR);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path report = REPORT_DIR.resolve("assistant-" + timestamp + ".json");

        String model = conversations.getFirst().turns().getFirst().model();
        EvaluationReport content = new EvaluationReport(
                model,
                AssistantAnswerGenerator.PROMPT_VERSION,
                LocalDate.now(clock),
                conversations
        );
        Files.writeString(report, jsonMapper.writer().withDefaultPrettyPrinter().writeValueAsString(content));

        return report;
    }

    /**
     * @param role  提問者的角色代碼
     * @param turns 依提問順序
     */
    private record Conversation(String name, String role, List<Expected> turns) {
    }

    /**
     * @param tools          這一輪一定要查的工具，用工具結果記錄的中文名稱
     * @param refuse         true 代表要直接拒絕，不能查任何工具
     * @param mustMention    回答一定要有的寫法，是正規表示式，例如「權限|看不到」
     * @param mustNotMention 回答不能出現的字
     */
    private record Expected(
            String question,
            Set<String> tools,
            boolean refuse,
            List<String> mustMention,
            List<String> mustNotMention
    ) {
    }

    //情境檔的內容：各服務的回應，客戶的分析用客戶 ID 對應
    private record Scenario(
            SalesAnalysisResponse salesAnalysis,
            Map<Long, SalesAnalysisResponse> customerSalesAnalyses,
            ShortageAnalysisResponse shortageAnalysis,
            CoolingAnalysisResponse coolingAnalysis,
            ReceivableAnalysisResponse receivableAnalysis,
            Map<Long, ReceivableAnalysisResponse> customerReceivableAnalyses,
            List<RevenueSourceResponse> revenueSources,
            List<NewOrderSourceResponse> newOrderSources,
            List<CancellationSourceResponse> cancellationSources,
            List<BacklogSourceResponse> backlogSources,
            List<CustomerResponse> customers,
            List<CompanyItemSummaryResponse> items,
            List<SalesOrderDetailResponse> salesOrders
    ) {
    }

    private record EvaluationReport(
            String model,
            String promptVersion,
            LocalDate scenarioToday,
            List<ConversationReport> conversations
    ) {
    }

    private record ConversationReport(String name, String role, List<TurnReport> turns) {
    }

    /**
     * @param factSupported       回答的數字與事實有沒有查到的資料支持；沒查資料時是 null
     * @param offerStyleFollowUps 寫成「要我……嗎？」的建議追問，只記錄不算失敗
     * @param problems            沒通過的檢查，空的代表這一輪通過
     */
    private record TurnReport(
            String question,
            AssistantTurnStatus status,
            String model,
            AiFailureReason failureReason,
            String errorMessage,
            String answer,
            List<String> sourceReferenceIds,
            List<String> followUpQuestions,
            List<TurnResponse.ToolCall> toolCalls,
            long elapsedMillis,
            Integer promptTokens,
            Integer completionTokens,
            Boolean factSupported,
            List<String> codeLeaks,
            List<String> englishWords,
            List<String> masterCodesInText,
            List<String> bareItemCodes,
            List<String> offerStyleFollowUps,
            List<String> problems
    ) {
    }
}
