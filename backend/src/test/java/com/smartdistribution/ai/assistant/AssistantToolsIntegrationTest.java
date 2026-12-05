package com.smartdistribution.ai.assistant;

import com.smartdistribution.ai.assistant.tool.AnalyticsTools;
import com.smartdistribution.ai.assistant.tool.AssistantTurnContext;
import com.smartdistribution.ai.assistant.tool.AssistantTurnContext.ToolCallRecord;
import com.smartdistribution.ai.assistant.tool.LookupTools;
import com.smartdistribution.ai.assistant.tool.SalesSourceTools;
import com.smartdistribution.ai.assistant.tool.ToolErrorProcessor;
import com.smartdistribution.ai.assistant.tool.ToolResults.FoundCustomer;
import com.smartdistribution.ai.assistant.tool.ToolResults.FoundCustomers;
import com.smartdistribution.ai.assistant.tool.ToolResults.RevenueLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.RevenueSources;
import com.smartdistribution.ai.assistant.tool.ToolResults.SalesOrderLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.SalesOrderResult;
import com.smartdistribution.ai.assistant.tool.ToolResults.SalesResult;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.receivable.ReceivableTestSupport;
import com.smartdistribution.shared.security.userdetails.CustomUserDetails;
import com.smartdistribution.shared.security.userdetails.CustomUserDetailsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * 營運助理的工具：發問者的權限照舊生效、回傳中文欄位且不帶單價與聯絡資料、查到的對象都登記成來源
 * 這裡直接呼叫工具方法，用 SecurityContext 扮演發問者；經過模型的完整流程在提問的 API 測試
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistantToolsIntegrationTest extends ReceivableTestSupport {

    //給 AI 的 JSON 不能有英文欄位名稱，例如 "unitPrice":；模型會照抄到回答裡
    private static final Pattern ENGLISH_KEY = Pattern.compile("\"[A-Za-z]+\"\\s*:");
    //改版前的來源編號格式，例如 CUSTOMER:12；模型看得到的地方不能再出現
    private static final Pattern OLD_REF_ID = Pattern.compile("[A-Z_]+:\\d+");

    @Autowired
    private AnalyticsTools analyticsTools;

    @Autowired
    private SalesSourceTools salesSourceTools;

    @Autowired
    private LookupTools lookupTools;

    @Autowired
    private ToolErrorProcessor toolErrorProcessor;

    @Autowired
    private CustomUserDetailsService customUserDetailsService;

    @Autowired
    private JsonMapper jsonMapper;

    private AssistantTurnContext turn;

    @BeforeEach
    void startTurn() {
        turn = new AssistantTurnContext(new SourceCatalog());
    }

    @AfterEach
    void clearAsker() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void customerLookupAndSalesOrderAreChineseWithoutPricesAndBecomeSources() throws Exception {
        String warehouseManager = login(createUser("wh-manager", "WAREHOUSE_MANAGER"));
        String salesManager = login(createUser("sales-manager", "SALES_MANAGER"));
        MainOrder order = createMainOrder(warehouseManager, salesManager, PaymentTerm.DUE_0);
        String customerCode = order.customer().getCustomerCode();
        String soNumber = jdbcTemplate.queryForObject(
                "SELECT so_number FROM sales_order WHERE id = ?",
                String.class,
                order.salesOrderId()
        );
        askAs(createUser("manager", "MANAGER"));

        FoundCustomers customers = lookupTools.findCustomers(order.customer().getName(), toolContext());
        //AI 用客戶代碼、單號、公司料號引用來源，不另外編來源編號
        assertThat(customers.customers()).extracting(FoundCustomer::code).containsExactly(customerCode);

        //第一次用單號搜尋訂單；查過之後單號已在來源清單，第二次直接從清單取 ID
        SalesOrderResult salesOrder = lookupTools.getSalesOrder(soNumber, toolContext());
        assertThat(lookupTools.getSalesOrder(soNumber, toolContext()).soNumber()).isEqualTo(soNumber);
        assertThat(salesOrder.status()).isEqualTo("已核准");
        assertThat(salesOrder.customerCode()).isEqualTo(customerCode);

        //PE 訂 10 個，庫存足夠，全數預留
        SalesOrderLine pe = salesOrder.lines().getFirst();
        assertThat(pe.unit()).isEqualTo("個");
        assertThat(pe.orderedQuantity()).isEqualByComparingTo("10");
        assertThat(pe.supply().reservedQuantity()).isEqualByComparingTo("10");
        assertThat(pe.supply().unplannedQuantity()).isEqualByComparingTo("0");

        //只有中文欄位，沒有單價、聯絡人與業務姓名；每個對象只有一個識別碼：代碼、料號或單號
        assertThat(jsonMapper.writeValueAsString(salesOrder))
                .doesNotContainPattern(ENGLISH_KEY)
                .doesNotContainPattern(OLD_REF_ID)
                .doesNotContain("單價", "聯絡", "業務", "來源編號");

        //查到的對象都登記成來源；每次呼叫都有紀錄
        assertThat(turn.catalog().references())
                .extracting(SourceReference::refId)
                .contains(customerCode, soNumber, order.pe().getItemCode(), order.pu().getItemCode());
        assertThat(turn.toolCalls())
                .extracting(ToolCallRecord::tool)
                .containsExactly("依名稱找客戶", "訂單詳情", "訂單詳情");
        assertThat(turn.toolCalls().get(1).arguments()).containsEntry("訂單", soNumber);
    }

    @Test
    void salesToolsUseTheSameNumbersAsAnalyticsWithoutUnitPrices() throws Exception {
        String warehouseManager = login(createUser("wh-manager", "WAREHOUSE_MANAGER"));
        String salesManager = login(createUser("sales-manager", "SALES_MANAGER"));
        String warehouse = login(createUser("warehouse", "WAREHOUSE"));
        String finance = login(createUser("finance", "FINANCE"));
        MainOrder order = createMainOrder(warehouseManager, salesManager, PaymentTerm.DUE_0);
        Long deliveryOrderId = shipAndPost(order, warehouse, "10", "5", today());
        //應收分析只算財務確認過的應收
        confirmReceivable(finance, findReceivableId(deliveryOrderId));
        String customerCode = order.customer().getCustomerCode();
        askAs(createUser("manager", "MANAGER"));

        //出貨明細：PE、PU 各一筆，單位是中文，不帶單價
        //這一輪還沒查過這個客戶：用主檔搜尋找到代碼相同的客戶，並登記成來源
        RevenueSources revenue = salesSourceTools.getRevenueSources(null, null, customerCode, null, toolContext());
        assertThat(revenue.totalCount()).isEqualTo(2);
        assertThat(revenue.lines()).extracting(RevenueLine::unit).containsOnly("個");
        assertThat(revenue.lines()).extracting(RevenueLine::customerCode).containsOnly(customerCode);
        assertThat(jsonMapper.writeValueAsString(revenue))
                .doesNotContainPattern(ENGLISH_KEY)
                .doesNotContainPattern(OLD_REF_ID)
                .doesNotContain("單價", "來源編號");
        assertThat(turn.catalog().references())
                .extracting(SourceReference::type)
                .contains(SourceType.RECEIVABLE, SourceType.SALES_ORDER, SourceType.CUSTOMER, SourceType.ITEM);

        //接單與營收沿用營運摘要的格式：PE 10 × 100＋PU 5 × 200
        SalesResult sales = analyticsTools.getSalesAnalysis(null, null, customerCode, null, toolContext());
        assertThat(sales.sales().metrics().getFirst().name()).isEqualTo("營收");
        assertThat(sales.sales().metrics().getFirst().current()).isEqualByComparingTo("2000");
        //含稅 2,100
        assertThat(analyticsTools.getReceivableAnalysis(customerCode, toolContext()).receivable().totalAmount())
                .isEqualByComparingTo("2100");
    }

    @Test
    void askerPermissionsStillApplyAndErrorsBecomeChineseMessages() {
        askAs(createUser("purchasing-manager", "PURCHASING_MANAGER"));

        //採購主管看不到應收：工具被應收分析服務擋下，模型收到中文訊息
        assertThatThrownBy(() -> analyticsTools.getReceivableAnalysis(null, toolContext()))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(messageToModel(new AccessDeniedException("Access Denied")))
                .isEqualTo(ToolErrorProcessor.ACCESS_DENIED);

        //看得到缺貨
        assertThat(analyticsTools.getShortageAnalysis(null, toolContext()).asOf()).isEqualTo(today());

        //料號查不到（例如帶成客戶代碼）、日期格式不對：訊息是中文，原樣交回模型，讓它換參數
        Throwable unknownItem = catchThrowable(() -> analyticsTools.getShortageAnalysis("CUS-000001", toolContext()));
        assertThat(unknownItem).isInstanceOf(IllegalArgumentException.class);
        assertThat(messageToModel(unknownItem)).contains("CUS-000001", "依名稱找料號");

        Throwable wrongDate = catchThrowable(
                () -> salesSourceTools.getRevenueSources("2026/11/01", null, null, null, toolContext())
        );
        assertThat(messageToModel(wrongDate)).contains("2026-11-01");

        //沒預期到的錯誤，不把內部訊息交給模型
        assertThat(messageToModel(new IllegalStateException("內部錯誤"))).isEqualTo(ToolErrorProcessor.UNEXPECTED);

        //代號重複：分不出 AI 引用的是哪一筆，不交回模型，讓這一輪失敗
        SourceCatalog conflicting = new SourceCatalog();
        conflicting.register(SourceType.ITEM, 1L, "SO-000001", "取名像單號的料號");
        Throwable conflict = catchThrowable(
                () -> conflicting.register(SourceType.SALES_ORDER, 1L, "SO-000001", null)
        );
        assertThatThrownBy(() -> messageToModel(conflict)).isSameAs(conflict);
    }

    //用這個使用者的身分呼叫工具，和他從 API 提問時一樣
    private void askAs(AppUser user) {
        CustomUserDetails details = customUserDetailsService.loadUserById(user.getId());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(details, null, details.getAuthorities())
        );
    }

    private ToolContext toolContext() {
        return new ToolContext(turn.toToolContext());
    }

    private String messageToModel(Throwable cause) {
        ToolDefinition definition = ToolDefinition.builder()
                .name("testTool")
                .description("測試用")
                .inputSchema("{}")
                .build();
        return toolErrorProcessor.process(new ToolExecutionException(definition, cause));
    }
}
