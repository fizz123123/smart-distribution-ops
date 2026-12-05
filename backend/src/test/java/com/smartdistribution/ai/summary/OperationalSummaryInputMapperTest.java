package com.smartdistribution.ai.summary;

import com.smartdistribution.ai.common.input.AnalyticsInput;
import com.smartdistribution.ai.common.input.AnalyticsInputMapper;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Filters;
import com.smartdistribution.ai.summary.mapper.OperationalSummaryInputMapper;
import com.smartdistribution.ai.summary.mapper.OperationalSummaryInputMapper.FilterTarget;
import com.smartdistribution.ai.summary.mapper.OperationalSummaryInputMapper.SummaryFilters;
import com.smartdistribution.analytics.common.dto.response.AnalyticsPeriodResponse;
import com.smartdistribution.analytics.common.dto.response.MetricComparison;
import com.smartdistribution.analytics.common.service.AnalyticsNote;
import com.smartdistribution.analytics.common.service.AnalyticsPeriod;
import com.smartdistribution.analytics.common.service.SupplyStatus;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.cooling.service.CoolingLevel;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.analytics.shortage.service.ShortageRisk;
import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.receivable.service.DueStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 分析結果整理成 AI 輸入：數字原樣搬過去、清單截斷並附總數、來源清單不重複
 */
class OperationalSummaryInputMapperTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    private static final AnalyticsPeriod PERIOD = AnalyticsPeriod.resolve(null, null, TODAY);
    //改版前的來源編號格式，例如 CUSTOMER:12
    private static final Pattern OLD_REF_ID = Pattern.compile("[A-Z_]+:\\d+");
    //英文欄位名稱，例如來源清單的 "id":、"type":；模型看得到的輸入只有中文欄位
    private static final Pattern ENGLISH_KEY = Pattern.compile("\"[A-Za-z]+\"\\s*:");

    private final OperationalSummaryInputMapper mapper = new OperationalSummaryInputMapper(new AnalyticsInputMapper());
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    //JUnit 每個測試方法都建新的測試物件，每個測試各有一份來源清單
    private final SourceCatalog catalog = new SourceCatalog();

    @Test
    void salesMetricsKeepNotesAndContributionsBecomeSources() {
        OperationalSummaryInput input = mapper.toInput(
                PERIOD, TODAY, SummaryFilters.NONE, List.of(SummarySection.SALES), sales(), null, null, null, catalog
        );

        //前期為 0 的說明要帶給 AI，AI 才會寫進資料限制
        AnalyticsInput.Metric revenue = input.sales().metrics().getFirst();
        assertThat(revenue.name()).isEqualTo("營收");
        assertThat(revenue.current()).isEqualByComparingTo("5000");
        assertThat(revenue.changeRate()).isNull();
        //代碼已經換成中文，模型沒有代碼可以照抄
        assertThat(revenue.note()).isEqualTo("前期是 0，沒有變化率");

        //AI 用代碼引用來源，不另外編來源編號
        assertThat(input.sales().customerIncreases().getFirst().code()).isEqualTo("C1");
        assertThat(input.sales().itemDecreases().getFirst().code()).isEqualTo("ITEM-7");
        assertThat(catalog.references())
                .extracting(SourceReference::refId)
                .containsExactly("C1", "ITEM-7");

        //沒有包含的區塊是 null，也不列在 includedSections
        assertThat(input.includedSections()).containsExactly("接單與營收");
        assertThat(input.shortage()).isNull();
        assertThat(input.customerCooling()).isNull();
        assertThat(input.receivable()).isNull();
    }

    @Test
    void shortageListsAreCutWithTotalsAndOnlyListedOrdersBecomeSources() {
        List<ShortageAnalysisResponse.ItemRisk> items = IntStream.rangeClosed(1, 12)
                .mapToObj(OperationalSummaryInputMapperTest::itemRisk)
                .toList();
        List<ShortageAnalysisResponse.SupplierPerformance> suppliers = IntStream.rangeClosed(1, 6)
                .mapToObj(OperationalSummaryInputMapperTest::supplier)
                .toList();

        OperationalSummaryInput input = mapper.toInput(
                PERIOD, TODAY, SummaryFilters.NONE, List.of(SummarySection.SHORTAGE),
                null, new ShortageAnalysisResponse(TODAY, items, suppliers), null, null, catalog
        );

        assertThat(input.shortage().totalItemCount()).isEqualTo(12);
        assertThat(input.shortage().items()).hasSize(10);
        assertThat(input.shortage().totalSupplierCount()).isEqualTo(6);
        assertThat(input.shortage().suppliers()).hasSize(5);

        //每個料號有 5 張受影響的 SO，只列 3 張，也只登記這 3 張
        AnalyticsInput.ShortageItem first = input.shortage().items().getFirst();
        assertThat(first.risks()).containsExactly("可用量低於安全庫存", "已核准的訂單還有尚待規劃的數量");
        assertThat(first.unit()).isEqualTo("個");
        assertThat(first.affectedLineCount()).isEqualTo(5);
        assertThat(first.affectedSalesOrders())
                .extracting(AnalyticsInput.AffectedSalesOrder::soNumber)
                .containsExactly("SO-1", "SO-2", "SO-3");
        assertThat(catalog.references()).extracting(SourceReference::refId).doesNotContain("SO-4", "ITEM-11");
    }

    @Test
    void purchaseOrdersCarrySupplierAndLinesOfSamePurchaseOrderAreMerged() {
        //PO 88 有兩行是這個料號，合成一筆、未到數量相加；PO 91 還沒核准
        ShortageAnalysisResponse.ItemRisk item = itemRisk(1, List.of(
                purchaseOrder(88L, 3L, "APPROVED", "3"),
                purchaseOrder(88L, 3L, "APPROVED", "2"),
                purchaseOrder(91L, 5L, "PENDING_APPROVAL", "4")
        ));

        OperationalSummaryInput input = mapper.toInput(
                PERIOD, TODAY, SummaryFilters.NONE, List.of(SummarySection.SHORTAGE),
                null, new ShortageAnalysisResponse(TODAY, List.of(item), List.of()), null, null, catalog
        );

        List<AnalyticsInput.RelatedPurchaseOrder> purchaseOrders =
                input.shortage().items().getFirst().purchaseOrders();
        assertThat(purchaseOrders).extracting(AnalyticsInput.RelatedPurchaseOrder::poNumber)
                .containsExactly("PO-88", "PO-91");
        assertThat(purchaseOrders.getFirst().openQty()).isEqualByComparingTo("5");
        assertThat(purchaseOrders.getFirst().status()).isEqualTo("已核准");
        assertThat(purchaseOrders.getLast().status()).isEqualTo("尚未核准");

        //料號與供應商的對應有根據，供應商也成為可以引用的來源
        assertThat(purchaseOrders.getFirst().supplierCode()).isEqualTo("S3");
        assertThat(catalog.references())
                .filteredOn(source -> source.refId().equals("S3"))
                .singleElement()
                .satisfies(source -> assertThat(source.name()).isEqualTo("供應商 3"));
    }

    @Test
    void coolingKeepsRatedCustomersAndOverdueIsSortedByAmount() {
        CoolingAnalysisResponse cooling = new CoolingAnalysisResponse(TODAY, null, List.of(
                coolingCustomer(1L, CoolingLevel.HIGH),
                coolingCustomer(2L, CoolingLevel.MEDIUM),
                coolingCustomer(3L, null)
        ));
        ReceivableAnalysisResponse receivable = receivable(List.of(
                dueReceivable(11L, DueStatus.OVERDUE, "300"),
                dueReceivable(12L, DueStatus.DUE_SOON, "900"),
                dueReceivable(13L, DueStatus.OVERDUE, "800")
        ));

        OperationalSummaryInput input = mapper.toInput(
                PERIOD, TODAY, SummaryFilters.NONE, List.of(SummarySection.CUSTOMER_COOLING, SummarySection.RECEIVABLE),
                null, null, cooling, receivable, catalog
        );

        assertThat(input.includedSections()).containsExactly("交易降溫", "應收與逾期");
        assertThat(input.customerCooling().totalCount()).isEqualTo(2);
        assertThat(input.customerCooling().customers())
                .extracting(AnalyticsInput.CoolingCustomer::code)
                .containsExactly("C1", "C2");

        //還沒逾期的不列；逾期的依未收金額由高到低
        assertThat(input.receivable().topOverdue())
                .extracting(AnalyticsInput.OverdueReceivable::receivableNumber)
                .containsExactly("AR-13", "AR-11");
        //附上客戶名稱，模型才不會用來源編號稱呼客戶
        assertThat(input.receivable().topOverdue().getFirst().customerName()).isEqualTo("客戶 1");
    }

    @Test
    void sameCustomerIsListedOnceWithItsName() {
        CoolingAnalysisResponse cooling = new CoolingAnalysisResponse(
                TODAY, null, List.of(coolingCustomer(1L, CoolingLevel.HIGH))
        );

        //篩選條件和營收貢獻、交易降溫都是同一個客戶
        OperationalSummaryInput input = mapper.toInput(
                PERIOD,
                TODAY,
                new SummaryFilters(new FilterTarget(1L, "C1", "客戶 1"), null, true),
                List.of(SummarySection.SALES, SummarySection.CUSTOMER_COOLING),
                sales(), null, cooling, null,
                catalog
        );

        assertThat(input.filters().customer()).isEqualTo(new Filters.Target("C1", "客戶 1"));
        assertThat(input.filters().responsibleSalesFiltered()).isTrue();
        assertThat(catalog.references())
                .filteredOn(source -> source.refId().equals("C1"))
                .singleElement()
                .satisfies(source -> assertThat(source.name()).isEqualTo("客戶 1"));
    }

    @Test
    void eachObjectHasOneIdentifier() {
        //同一筆資料有兩個識別碼時，模型會把用不到的那一個寫進給人看的文字：輸入裡只有代碼、料號與單號
        ShortageAnalysisResponse.ItemRisk item = itemRisk(1, List.of(purchaseOrder(88L, 3L, "APPROVED", "3")));
        OperationalSummaryInput input = mapper.toInput(
                PERIOD,
                TODAY,
                new SummaryFilters(new FilterTarget(1L, "C1", "客戶 1"), null, false),
                List.of(SummarySection.values()),
                sales(),
                new ShortageAnalysisResponse(TODAY, List.of(item), List.of(supplier(3))),
                new CoolingAnalysisResponse(TODAY, null, List.of(coolingCustomer(1L, CoolingLevel.HIGH))),
                receivable(List.of(dueReceivable(11L, DueStatus.OVERDUE, "300"))),
                catalog
        );

        //來源清單有資料庫 ID 與類型，不放進輸入
        assertThat(jsonMapper.writeValueAsString(input))
                .doesNotContain("來源編號", "可引用的來源")
                .doesNotContainPattern(OLD_REF_ID)
                .doesNotContainPattern(ENGLISH_KEY);
        assertThat(catalog.references()).extracting(SourceReference::refId)
                .containsExactlyInAnyOrder("C1", "ITEM-7", "ITEM-1", "SO-1", "SO-2", "SO-3", "PO-88", "S3", "AR-11");
    }

    // ===== 測試資料 =====

    private static MetricComparison comparison(String current, String previous) {
        return new MetricComparison(new BigDecimal(current), new BigDecimal(previous), BigDecimal.ZERO, null, null);
    }

    private static SalesAnalysisResponse sales() {
        MetricComparison revenue = new MetricComparison(
                new BigDecimal("5000"), BigDecimal.ZERO, new BigDecimal("5000"), null, AnalyticsNote.NO_PRIOR_BASELINE
        );
        MetricComparison other = comparison("1", "1");
        SalesAnalysisResponse.OnTimeStats onTime = new SalesAnalysisResponse.OnTimeStats(
                4, 3, new BigDecimal("0.75"), null
        );

        return new SalesAnalysisResponse(
                AnalyticsPeriodResponse.from(PERIOD),
                new SalesAnalysisResponse.Comparison(
                        revenue, other, other, other, other, other, other, other,
                        new SalesAnalysisResponse.OnTimeDelivery(onTime, onTime)
                ),
                List.of(),
                new SalesAnalysisResponse.Contributions(
                        List.of(contribution(1L, "C1", "客戶 1")),
                        List.of(),
                        List.of(),
                        List.of(contribution(7L, "ITEM-7", "料號 7"))
                ),
                new SalesAnalysisResponse.Backlog(
                        BigDecimal.TEN, 1, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0,
                        List.of(new SalesAnalysisResponse.SupplyStatusAmount(SupplyStatus.READY, BigDecimal.TEN, 1))
                )
        );
    }

    private static SalesAnalysisResponse.Contribution contribution(Long id, String code, String name) {
        return new SalesAnalysisResponse.Contribution(
                id, code, name, new BigDecimal("300"), new BigDecimal("100"), new BigDecimal("200")
        );
    }

    private static ShortageAnalysisResponse.ItemRisk itemRisk(int number) {
        return itemRisk(number, List.of());
    }

    private static ShortageAnalysisResponse.ItemRisk itemRisk(
            int number,
            List<ShortageAnalysisResponse.PurchaseOrderRef> purchaseOrders
    ) {
        List<ShortageAnalysisResponse.AffectedLine> lines = IntStream.rangeClosed(1, 5)
                .mapToObj(index -> new ShortageAnalysisResponse.AffectedLine(
                        100L + index, "SO-" + index, 1000L + index, 1, 1L, "C1", "客戶 1",
                        TODAY, BigDecimal.ONE, BigDecimal.ONE, SupplyStatus.UNPLANNED, List.of()
                ))
                .toList();

        return new ShortageAnalysisResponse.ItemRisk(
                (long) number, "ITEM-" + number, "料號 " + number, UnitOfMeasure.PCS, true,
                List.of(ShortageRisk.BELOW_SAFETY_STOCK), List.of(ShortageRisk.UNPLANNED_DEMAND),
                TODAY,
                new ShortageAnalysisResponse.Stock(
                        BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ONE,
                        BigDecimal.ONE, null, BigDecimal.TEN, null, BigDecimal.TEN
                ),
                new ShortageAnalysisResponse.Replenishment(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO),
                lines,
                purchaseOrders
        );
    }

    private static ShortageAnalysisResponse.PurchaseOrderRef purchaseOrder(
            Long id,
            Long supplierId,
            String status,
            String openQty
    ) {
        return new ShortageAnalysisResponse.PurchaseOrderRef(
                id, "PO-" + id, supplierId, "S" + supplierId, "供應商 " + supplierId,
                status, TODAY, new BigDecimal(openQty)
        );
    }

    private static ShortageAnalysisResponse.SupplierPerformance supplier(int number) {
        return new ShortageAnalysisResponse.SupplierPerformance(
                (long) number, "S" + number, "供應商 " + number, 4, 2, new BigDecimal("0.5"), null,
                BigDecimal.TEN, 4, 0, BigDecimal.ZERO, 0
        );
    }

    private static CoolingAnalysisResponse.CustomerCooling coolingCustomer(Long id, CoolingLevel level) {
        MetricComparison evidence = comparison("1", "2");

        return new CoolingAnalysisResponse.CustomerCooling(
                id, "C" + id, "客戶 " + id, true, level, null, TODAY.minusDays(60), 60, 5, 5,
                new BigDecimal("20"), new BigDecimal("3"), new BigDecimal("1000"),
                new CoolingAnalysisResponse.Evidence(evidence, evidence, evidence, 0, 0, 0)
        );
    }

    private static ReceivableAnalysisResponse receivable(List<ReceivableAnalysisResponse.DueReceivable> due) {
        ReceivableAnalysisResponse.DueGroup group = new ReceivableAnalysisResponse.DueGroup(1, BigDecimal.TEN, 0);

        return new ReceivableAnalysisResponse(
                TODAY,
                new ReceivableAnalysisResponse.Summary(
                        BigDecimal.TEN, BigDecimal.TEN, 0, BigDecimal.ZERO, group, group
                ),
                List.of(),
                due
        );
    }

    private static ReceivableAnalysisResponse.DueReceivable dueReceivable(Long id, DueStatus status, String amount) {
        return new ReceivableAnalysisResponse.DueReceivable(
                id, "AR-" + id, "CONFIRMED", status, 1L, "C1", "客戶 1", 1L, "SO-1", 1L, "DO-1",
                TODAY.minusDays(10), 10, new BigDecimal(amount)
        );
    }
}
