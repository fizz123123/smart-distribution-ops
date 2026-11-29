package com.smartdistribution.ai.summary.mapper;

import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.AgingGroup;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Backlog;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Comparison;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Contribution;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.CoolingCustomer;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.CustomerCooling;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Filters;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Metric;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.OnTimeDelivery;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.OverdueReceivable;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Period;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Receivable;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.RelatedPurchaseOrder;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Sales;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Shortage;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.ShortageItem;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.SupplierPerformance;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.SupplyStatusAmount;
import com.smartdistribution.analytics.common.dto.response.MetricComparison;
import com.smartdistribution.analytics.common.service.AnalyticsPeriod;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.receivable.service.DueStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 把儀表板四組分析的結果整理成給 AI 的輸入
 * 只搬數字、不重算；清單截到固定筆數並附總數；順手登記每個可以點回系統的來源
 */
@Component
public class OperationalSummaryInputMapper {

    static final int TOP_ITEMS = 10;
    static final int TOP_SUPPLIERS = 5;
    static final int TOP_COOLING_CUSTOMERS = 10;
    static final int TOP_OVERDUE_RECEIVABLES = 10;
    static final int REFS_PER_ITEM = 3;

    /**
     * 整理輸入；沒有包含的區塊傳 null，輸入裡對應的區塊也是 null
     *
     * @param period 本期與前期
     * @param asOf 狀態型分析的基準日，也就是今天
     * @param scope 篩選條件
     * @param sales 接單與營收分析
     * @param shortage 缺貨與採購分析
     * @param cooling 交易降溫分析
     * @param receivable 應收與逾期分析
     * @return 給 AI 的輸入，含這次可以引用的來源清單
     */
    public OperationalSummaryInput toInput(
            AnalyticsPeriod period,
            LocalDate asOf,
            Scope scope,
            SalesAnalysisResponse sales,
            ShortageAnalysisResponse shortage,
            CoolingAnalysisResponse cooling,
            ReceivableAnalysisResponse receivable
    ) {
        SourceCatalog catalog = new SourceCatalog();

        Sales salesInput = sales == null ? null : toSales(sales, catalog);
        Shortage shortageInput = shortage == null ? null : toShortage(shortage, catalog);
        CustomerCooling coolingInput = cooling == null ? null : toCooling(cooling, catalog);
        Receivable receivableInput = receivable == null ? null : toReceivable(receivable, catalog);
        //篩選條件最後登記：同一個客戶或料號在分析裡出現過時，來源清單保留帶代碼與名稱的那一筆
        Filters filters = toFilters(scope, catalog);

        return new OperationalSummaryInput(
                new Period(
                        period.from(),
                        period.to(),
                        period.previousFrom(),
                        period.previousTo(),
                        period.complete(),
                        asOf
                ),
                includedSections(sales, shortage, cooling, receivable),
                filters,
                salesInput,
                shortageInput,
                coolingInput,
                receivableInput,
                catalog.references()
        );
    }

    //有傳進來的分析就是這次包含的區塊，順序和 SummarySection 相同；給 AI 看的是中文名稱
    private static List<String> includedSections(
            SalesAnalysisResponse sales,
            ShortageAnalysisResponse shortage,
            CoolingAnalysisResponse cooling,
            ReceivableAnalysisResponse receivable
    ) {
        List<SummarySection> sections = new ArrayList<>();
        if (sales != null) {
            sections.add(SummarySection.SALES);
        }
        if (shortage != null) {
            sections.add(SummarySection.SHORTAGE);
        }
        if (cooling != null) {
            sections.add(SummarySection.CUSTOMER_COOLING);
        }
        if (receivable != null) {
            sections.add(SummarySection.RECEIVABLE);
        }
        return sections.stream()
                .map(InputLabels::of)
                .toList();
    }

    /**
     * 摘要的篩選條件，和儀表板相同；null 代表不篩選
     */
    public record Scope(
            Long customerId,
            Long companyItemId,
            Long responsibleSalesUserId
    ) {
    }

    private static Filters toFilters(Scope scope, SourceCatalog catalog) {
        String customerRefId = scope.customerId() == null
                ? null
                : catalog.register(SourceType.CUSTOMER, scope.customerId(), null, null);
        String itemRefId = scope.companyItemId() == null
                ? null
                : catalog.register(SourceType.ITEM, scope.companyItemId(), null, null);

        return new Filters(customerRefId, itemRefId, scope.responsibleSalesUserId() != null);
    }

    // ===== 接單與營收 =====

    private static Sales toSales(SalesAnalysisResponse sales, SourceCatalog catalog) {
        SalesAnalysisResponse.Comparison comparison = sales.comparison();
        List<Metric> metrics = List.of(
                //name 用中文：英文的指標代號會被模型照抄到給人看的文字裡
                metric("營收", "已過帳 DO 的實際出貨未稅金額，不是會計營收", comparison.revenue()),
                metric("新增核准接單額", "核准日在期間內的 SO 明細小計", comparison.newOrderAmount()),
                metric("核准取消額", "核准日在期間內的取消數量 × 單價", comparison.cancellationAmount()),
                metric("淨接單額", "新增核准接單額 − 核准取消額", comparison.netOrderAmount()),
                metric("新增核准 SO 張數", "核准日在期間內的 SO 張數", comparison.newOrderCount()),
                metric("平均每張 SO 接單額", "新增核准接單額 ÷ 新增核准 SO 張數", comparison.averageOrderAmount()),
                metric("有出貨的客戶數", "期間內有已過帳 DO 的客戶數", comparison.activeCustomerCount()),
                metric("有下單的客戶數", "期間內有 SO 核准的客戶數", comparison.orderingCustomerCount())
        );

        SalesAnalysisResponse.OnTimeDelivery onTime = comparison.onTimeDelivery();
        OnTimeDelivery onTimeDelivery = new OnTimeDelivery(
                onTime.current().rate(),
                InputLabels.of(onTime.current().note()),
                onTime.current().shippedLineCount(),
                onTime.previous().rate(),
                InputLabels.of(onTime.previous().note()),
                onTime.previous().shippedLineCount()
        );

        SalesAnalysisResponse.Contributions contributions = sales.contributions();
        SalesAnalysisResponse.Backlog backlog = sales.backlog();

        return new Sales(
                metrics,
                onTimeDelivery,
                toContributions(contributions.customerIncreases(), SourceType.CUSTOMER, catalog),
                toContributions(contributions.customerDecreases(), SourceType.CUSTOMER, catalog),
                toContributions(contributions.itemIncreases(), SourceType.ITEM, catalog),
                toContributions(contributions.itemDecreases(), SourceType.ITEM, catalog),
                new Backlog(
                        backlog.amount(),
                        backlog.lineCount(),
                        backlog.overdueAmount(),
                        backlog.overdueLineCount(),
                        backlog.shortageImpactAmount(),
                        backlog.shortageImpactLineCount(),
                        backlog.bySupplyStatus().stream()
                                .map(status -> new SupplyStatusAmount(
                                        InputLabels.of(status.status()),
                                        status.amount(),
                                        status.lineCount()
                                ))
                                .toList()
                )
        );
    }

    private static Metric metric(String name, String description, MetricComparison comparison) {
        return new Metric(
                name,
                description,
                comparison.current(),
                comparison.previous(),
                comparison.change(),
                comparison.changeRate(),
                InputLabels.of(comparison.note())
        );
    }

    private static Comparison comparison(MetricComparison comparison) {
        return new Comparison(
                comparison.current(),
                comparison.previous(),
                comparison.change(),
                comparison.changeRate(),
                InputLabels.of(comparison.note())
        );
    }

    private static List<Contribution> toContributions(
            List<SalesAnalysisResponse.Contribution> contributions,
            SourceType type,
            SourceCatalog catalog
    ) {
        return contributions.stream()
                .map(contribution -> new Contribution(
                        catalog.register(type, contribution.id(), contribution.code(), contribution.name()),
                        contribution.code(),
                        contribution.name(),
                        contribution.currentAmount(),
                        contribution.previousAmount(),
                        contribution.change()
                ))
                .toList();
    }

    // ===== 缺貨與採購 =====

    private static Shortage toShortage(ShortageAnalysisResponse shortage, SourceCatalog catalog) {
        List<ShortageItem> items = shortage.items().stream()
                .limit(TOP_ITEMS)
                .map(item -> toShortageItem(item, catalog))
                .toList();

        //分析已經依準時到貨率由低到高排序，前幾家就是最需要注意的
        List<SupplierPerformance> suppliers = shortage.suppliers().stream()
                .limit(TOP_SUPPLIERS)
                .map(supplier -> new SupplierPerformance(
                        catalog.register(
                                SourceType.SUPPLIER,
                                supplier.supplierId(),
                                supplier.supplierCode(),
                                supplier.supplierName()
                        ),
                        supplier.supplierCode(),
                        supplier.supplierName(),
                        supplier.onTimeRate(),
                        InputLabels.of(supplier.onTimeNote()),
                        supplier.averageLeadTimeDays(),
                        supplier.exceptionRate(),
                        supplier.overduePurchaseOrderCount()
                ))
                .toList();

        return new Shortage(shortage.items().size(), items, shortage.suppliers().size(), suppliers);
    }

    private static ShortageItem toShortageItem(ShortageAnalysisResponse.ItemRisk item, SourceCatalog catalog) {
        String itemRefId = catalog.register(SourceType.ITEM, item.companyItemId(), item.itemCode(), item.itemName());

        List<String> risks = Stream.concat(item.stockRisks().stream(), item.supplyRisks().stream())
                .map(InputLabels::of)
                .toList();

        //只登記實際放進輸入的前幾張單據，沒列出的不會出現在來源清單
        List<String> salesOrderRefIds = item.affectedLines().stream()
                .map(line -> catalog.register(SourceType.SALES_ORDER, line.salesOrderId(), line.soNumber(), null))
                .distinct()
                .limit(REFS_PER_ITEM)
                .toList();
        //同一張 PO 可能有好幾行是這個料號，合成一筆；分析已經依預計到貨日排序
        Map<Long, List<ShortageAnalysisResponse.PurchaseOrderRef>> linesByPurchaseOrder = item.purchaseOrders().stream()
                .collect(Collectors.groupingBy(
                        ShortageAnalysisResponse.PurchaseOrderRef::purchaseOrderId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
        List<RelatedPurchaseOrder> purchaseOrders = linesByPurchaseOrder.values().stream()
                .limit(REFS_PER_ITEM)
                .map(lines -> toRelatedPurchaseOrder(lines, catalog))
                .toList();

        ShortageAnalysisResponse.Stock stock = item.stock();
        ShortageAnalysisResponse.Replenishment replenishment = item.replenishment();

        return new ShortageItem(
                itemRefId,
                item.itemCode(),
                item.itemName(),
                item.baseUnit().getDisplayName(),
                risks,
                item.earliestDeliveryDate(),
                stock.availableQty(),
                stock.safetyStockQty(),
                stock.reorderPoint(),
                stock.coverageDays(),
                InputLabels.of(stock.coverageNote()),
                stock.averageLeadTimeDays(),
                InputLabels.of(stock.leadTimeNote()),
                replenishment.unplannedQty(),
                replenishment.plannedNotOrderedQty(),
                replenishment.inTransitQty(),
                item.affectedLines().size(),
                salesOrderRefIds,
                purchaseOrders
        );
    }

    //PO 的供應商也登記成來源：料號和供應商的對應只有這裡有，AI 談到該找哪家供應商時才有根據
    private static RelatedPurchaseOrder toRelatedPurchaseOrder(
            List<ShortageAnalysisResponse.PurchaseOrderRef> lines,
            SourceCatalog catalog
    ) {
        ShortageAnalysisResponse.PurchaseOrderRef first = lines.getFirst();
        String supplierRefId = first.supplierId() == null
                ? null
                : catalog.register(SourceType.SUPPLIER, first.supplierId(), first.supplierCode(), first.supplierName());

        return new RelatedPurchaseOrder(
                catalog.register(SourceType.PURCHASE_ORDER, first.purchaseOrderId(), first.poNumber(), null),
                first.poNumber(),
                supplierRefId,
                first.supplierName(),
                InputLabels.purchaseOrderStatus(first.status()),
                first.expectedArrivalDate(),
                lines.stream()
                        .map(ShortageAnalysisResponse.PurchaseOrderRef::openQty)
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
        );
    }

    // ===== 交易降溫 =====

    private static CustomerCooling toCooling(CoolingAnalysisResponse cooling, SourceCatalog catalog) {
        //分析回傳所有有交易的客戶，沒評級的也在裡面；摘要只看 HIGH、MEDIUM，順序沿用分析的排序
        List<CoolingAnalysisResponse.CustomerCooling> cooled = cooling.customers().stream()
                .filter(customer -> customer.level() != null)
                .toList();

        List<CoolingCustomer> customers = cooled.stream()
                .limit(TOP_COOLING_CUSTOMERS)
                .map(customer -> new CoolingCustomer(
                        catalog.register(
                                SourceType.CUSTOMER,
                                customer.customerId(),
                                customer.customerCode(),
                                customer.customerName()
                        ),
                        customer.customerCode(),
                        customer.customerName(),
                        InputLabels.of(customer.level()),
                        customer.lastTradeDate(),
                        customer.daysSinceLastTrade(),
                        customer.averageCycleDays(),
                        customer.cycleRatio(),
                        customer.averageMonthlyRevenue(),
                        comparison(customer.evidence().orderCount()),
                        comparison(customer.evidence().orderAmount()),
                        comparison(customer.evidence().revenue()),
                        customer.evidence().shortageLineCount(),
                        customer.evidence().cancellationCount(),
                        customer.evidence().lateShipmentLineCount()
                ))
                .toList();

        return new CustomerCooling(cooled.size(), customers);
    }

    // ===== 應收與逾期 =====

    private static Receivable toReceivable(ReceivableAnalysisResponse receivable, SourceCatalog catalog) {
        ReceivableAnalysisResponse.Summary summary = receivable.summary();

        List<AgingGroup> aging = receivable.aging().stream()
                .map(group -> new AgingGroup(InputLabels.of(group.bucket()), group.count(), group.outstandingAmount()))
                .toList();

        List<OverdueReceivable> topOverdue = receivable.dueReceivables().stream()
                .filter(due -> due.dueStatus() == DueStatus.OVERDUE)
                .sorted(Comparator.comparing(
                        ReceivableAnalysisResponse.DueReceivable::outstandingAmount,
                        Comparator.reverseOrder()
                ))
                .limit(TOP_OVERDUE_RECEIVABLES)
                .map(due -> new OverdueReceivable(
                        catalog.register(SourceType.RECEIVABLE, due.receivableId(), due.receivableNumber(), null),
                        due.receivableNumber(),
                        catalog.register(SourceType.CUSTOMER, due.customerId(), due.customerCode(), due.customerName()),
                        due.customerName(),
                        due.dueDate(),
                        due.daysPastDue(),
                        due.outstandingAmount()
                ))
                .toList();

        return new Receivable(
                summary.totalAmount(),
                summary.outstandingAmount(),
                summary.dueSoon().count(),
                summary.dueSoon().outstandingAmount(),
                summary.overdue().count(),
                summary.overdue().outstandingAmount(),
                aging,
                topOverdue
        );
    }
}
