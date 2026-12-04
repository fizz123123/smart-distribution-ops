package com.smartdistribution.ai.common.input;

import com.smartdistribution.ai.common.input.AnalyticsInput.AffectedSalesOrder;
import com.smartdistribution.ai.common.input.AnalyticsInput.AgingGroup;
import com.smartdistribution.ai.common.input.AnalyticsInput.Backlog;
import com.smartdistribution.ai.common.input.AnalyticsInput.Comparison;
import com.smartdistribution.ai.common.input.AnalyticsInput.Contribution;
import com.smartdistribution.ai.common.input.AnalyticsInput.CoolingCustomer;
import com.smartdistribution.ai.common.input.AnalyticsInput.CustomerCooling;
import com.smartdistribution.ai.common.input.AnalyticsInput.Metric;
import com.smartdistribution.ai.common.input.AnalyticsInput.OnTimeDelivery;
import com.smartdistribution.ai.common.input.AnalyticsInput.OverdueReceivable;
import com.smartdistribution.ai.common.input.AnalyticsInput.Receivable;
import com.smartdistribution.ai.common.input.AnalyticsInput.RelatedPurchaseOrder;
import com.smartdistribution.ai.common.input.AnalyticsInput.Sales;
import com.smartdistribution.ai.common.input.AnalyticsInput.Shortage;
import com.smartdistribution.ai.common.input.AnalyticsInput.ShortageItem;
import com.smartdistribution.ai.common.input.AnalyticsInput.SupplierPerformance;
import com.smartdistribution.ai.common.input.AnalyticsInput.SupplyStatusAmount;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.analytics.common.dto.response.MetricComparison;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.receivable.service.DueStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 儀表板分析的回應 → 給 AI 看的格式（AnalyticsInput）
 * 只搬數字、不重算；清單截到固定筆數並附總數；順手把每個放進去的對象登記到 SourceCatalog
 * 營運摘要一次整理四個區塊；營運助理的工具一次只整理被問到的那一個
 */
@Component
public class AnalyticsInputMapper {

    private static final int TOP_ITEMS = 10;
    private static final int TOP_SUPPLIERS = 5;
    private static final int TOP_COOLING_CUSTOMERS = 10;
    private static final int TOP_OVERDUE_RECEIVABLES = 10;
    private static final int REFS_PER_ITEM = 3;

    // ===== 接單與營收 =====

    /**
     * @param sales 接單與營收分析的回應
     * @param catalog 這次的來源清單，放進去的對象都會登記
     * @return 給 AI 看的接單與營收
     */
    public Sales toSales(SalesAnalysisResponse sales, SourceCatalog catalog) {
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

    /**
     * @param shortage 缺貨與採購分析的回應
     * @param catalog 這次的來源清單，放進去的對象都會登記
     * @return 給 AI 看的缺貨與採購
     */
    public Shortage toShortage(ShortageAnalysisResponse shortage, SourceCatalog catalog) {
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

        //同一張 SO 可能有好幾行受影響，先合成一張再取前幾張；只登記放進輸入的，沒列出的不會出現在來源清單
        Map<Long, ShortageAnalysisResponse.AffectedLine> firstLineBySalesOrder = item.affectedLines().stream()
                .collect(Collectors.toMap(
                        ShortageAnalysisResponse.AffectedLine::salesOrderId,
                        line -> line,
                        (first, second) -> first,
                        LinkedHashMap::new
                ));
        List<AffectedSalesOrder> salesOrders = firstLineBySalesOrder.values().stream()
                .limit(REFS_PER_ITEM)
                .map(line -> new AffectedSalesOrder(
                        catalog.register(SourceType.SALES_ORDER, line.salesOrderId(), line.soNumber(), null),
                        line.soNumber()
                ))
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
                salesOrders,
                purchaseOrders
        );
    }

    //PO 的供應商也登記成來源：料號和供應商的對應只有這裡有，AI 談到該找哪家供應商時才有根據
    private static RelatedPurchaseOrder toRelatedPurchaseOrder(
            List<ShortageAnalysisResponse.PurchaseOrderRef> lines,
            SourceCatalog catalog
    ) {
        ShortageAnalysisResponse.PurchaseOrderRef first = lines.getFirst();
        String supplierRefId = catalog.register(
                SourceType.SUPPLIER, first.supplierId(), first.supplierCode(), first.supplierName()
        );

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

    /**
     * @param cooling 交易降溫分析的回應
     * @param catalog 這次的來源清單，放進去的對象都會登記
     * @return 給 AI 看的交易降溫
     */
    public CustomerCooling toCooling(CoolingAnalysisResponse cooling, SourceCatalog catalog) {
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

    /**
     * @param receivable 應收與逾期分析的回應
     * @param catalog 這次的來源清單，放進去的對象都會登記
     * @return 給 AI 看的應收與逾期
     */
    public Receivable toReceivable(ReceivableAnalysisResponse receivable, SourceCatalog catalog) {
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
