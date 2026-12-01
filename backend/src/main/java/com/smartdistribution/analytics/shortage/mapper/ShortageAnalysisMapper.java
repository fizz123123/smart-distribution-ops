package com.smartdistribution.analytics.shortage.mapper;

import com.smartdistribution.analytics.common.service.AnalyticsNote;
import com.smartdistribution.analytics.common.service.AnalyticsRules;
import com.smartdistribution.analytics.common.service.PurchaseStatusRules;
import com.smartdistribution.analytics.common.service.SupplyStatus;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse.AffectedLine;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse.ItemRisk;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse.PurchaseOrderRef;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse.Replenishment;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse.Stock;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse.SupplierPerformance;
import com.smartdistribution.analytics.shortage.repository.projection.CustomerNameProjection;
import com.smartdistribution.analytics.shortage.repository.projection.ItemStockProjection;
import com.smartdistribution.analytics.shortage.repository.projection.OpenPurchaseLineProjection;
import com.smartdistribution.analytics.shortage.repository.projection.SupplierPerformanceProjection;
import com.smartdistribution.analytics.shortage.service.ShortageRules;
import com.smartdistribution.sales.service.PurchaseSupplyProvider.LinkedPurchaseOrder;
import com.smartdistribution.sales.service.SalesOrderSupplyService.ApprovedLineSupply;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 把庫存、SO 明細的供應狀態與還沒結的 PO 依料號組起來，判斷風險，只留下有風險的料號；再加上供應商表現
 */
@Component
public class ShortageAnalysisMapper {

    //受影響的 SO 明細：還沒著落、會來不及，或排進的 PO 還沒核准；準時在途與已備齊的不算
    private static final Set<SupplyStatus> AFFECTED_STATUSES = EnumSet.of(
            SupplyStatus.UNPLANNED,
            SupplyStatus.PURCHASE_DELAY_RISK,
            SupplyStatus.PLANNED_NOT_ORDERED
    );

    /**
     * @param today         今天（台北時間）
     * @param items         每個料號的庫存、出貨量與採購週期
     * @param supplies      已核准 SO 明細的供應狀態，依交期排序
     * @param purchaseLines 還沒結的 PO 明細，依預計到貨日排序
     * @param customers     客戶 ID → 代碼與名稱
     * @param suppliers     最近六個月的供應商表現
     * @return 有風險的料號依最早交期排序；供應商依準時到貨率由低到高
     */
    public ShortageAnalysisResponse toResponse(
            LocalDate today,
            List<ItemStockProjection> items,
            List<ApprovedLineSupply> supplies,
            List<OpenPurchaseLineProjection> purchaseLines,
            Map<Long, CustomerNameProjection> customers,
            List<SupplierPerformanceProjection> suppliers
    ) {
        Map<Long, List<ApprovedLineSupply>> suppliesByItem = supplies.stream()
                .collect(Collectors.groupingBy(ApprovedLineSupply::companyItemId));
        Map<Long, List<OpenPurchaseLineProjection>> purchasesByItem = purchaseLines.stream()
                .collect(Collectors.groupingBy(OpenPurchaseLineProjection::companyItemId));

        List<ItemRisk> riskyItems = items.stream()
                .map(item -> toItemRisk(
                        item,
                        suppliesByItem.getOrDefault(item.companyItemId(), List.of()),
                        purchasesByItem.getOrDefault(item.companyItemId(), List.of()),
                        customers,
                        today
                ))
                .filter(item -> !item.stockRisks().isEmpty() || !item.supplyRisks().isEmpty())
                .sorted(Comparator
                        .comparing(ItemRisk::earliestDeliveryDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(ItemRisk::itemCode))
                .toList();

        //表現最差的在前；還沒有結束的明細、算不出準時到貨率的排最後
        List<SupplierPerformance> supplierPerformance = suppliers.stream()
                .map(ShortageAnalysisMapper::toSupplierPerformance)
                .sorted(Comparator
                        .comparing(SupplierPerformance::onTimeRate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(SupplierPerformance::supplierCode))
                .toList();

        return new ShortageAnalysisResponse(today, riskyItems, supplierPerformance);
    }

    private static SupplierPerformance toSupplierPerformance(SupplierPerformanceProjection supplier) {
        return new SupplierPerformance(
                supplier.supplierId(),
                supplier.supplierCode(),
                supplier.supplierName(),
                supplier.closedLineCount(),
                supplier.onTimeLineCount(),
                AnalyticsRules.ratio(supplier.onTimeLineCount(), supplier.closedLineCount()),
                supplier.closedLineCount() < ShortageRules.MIN_SUPPLIER_LINES ? AnalyticsNote.INSUFFICIENT_DATA : null,
                supplier.averageLeadTimeDays(),
                supplier.receiptLineCount(),
                supplier.exceptionLineCount(),
                AnalyticsRules.ratio(supplier.exceptionLineCount(), supplier.receiptLineCount()),
                supplier.overduePurchaseOrderCount()
        );
    }

    private static ItemRisk toItemRisk(
            ItemStockProjection item,
            List<ApprovedLineSupply> lines,
            List<OpenPurchaseLineProjection> purchaseLines,
            Map<Long, CustomerNameProjection> customers,
            LocalDate today
    ) {
        //已核准的是採購在途，還沒核准的是已規劃未下單
        BigDecimal inTransitQty = sumOpenQty(purchaseLines, line -> PurchaseStatusRules.isApproved(line.status()));
        BigDecimal plannedNotOrderedQty = sumOpenQty(
                purchaseLines, line -> !PurchaseStatusRules.isApproved(line.status())
        );
        BigDecimal unplannedQty = lines.stream()
                .map(ApprovedLineSupply::unplannedQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal coverageDays = ShortageRules.coverageDays(item.availableQty(), item.shippedQty());
        BigDecimal reorderPoint = ShortageRules.reorderPoint(
                item.shippedQty(), item.averageLeadTimeDays(), item.baseUnit()
        );

        //SO 明細關聯的 PO 一定也在這個料號還沒結的 PO 裡，供應商從這裡查，不必另外查採購模組
        Map<Long, OpenPurchaseLineProjection> openPurchaseById = purchaseLines.stream()
                .collect(Collectors.toMap(
                        OpenPurchaseLineProjection::purchaseOrderId,
                        line -> line,
                        (first, second) -> first
                ));
        List<AffectedLine> affectedLines = lines.stream()
                .map(line -> toAffectedLine(
                        line,
                        SupplyStatus.of(line, today),
                        customers.get(line.customerId()),
                        openPurchaseById
                ))
                .filter(line -> AFFECTED_STATUSES.contains(line.supplyStatus()))
                .toList();

        return new ItemRisk(
                item.companyItemId(),
                item.itemCode(),
                item.itemName(),
                item.baseUnit(),
                item.active(),
                ShortageRules.stockRisks(
                        item.active(), item.availableQty(), item.safetyStockQty(), inTransitQty, reorderPoint
                ),
                ShortageRules.supplyRisks(lines, purchaseLines, today),
                affectedLines.stream()
                        .map(AffectedLine::deliveryDate)
                        .filter(Objects::nonNull)
                        .min(Comparator.naturalOrder())
                        .orElse(null),
                new Stock(
                        item.onHandQty(),
                        item.reservedQty(),
                        item.availableQty(),
                        item.safetyStockQty(),
                        ShortageRules.averageDailyShipment(item.shippedQty()),
                        coverageDays,
                        coverageDays == null ? AnalyticsNote.NO_RECENT_USAGE : null,
                        item.averageLeadTimeDays(),
                        item.averageLeadTimeDays() == null ? AnalyticsNote.INSUFFICIENT_HISTORY : null,
                        reorderPoint
                ),
                new Replenishment(unplannedQty, plannedNotOrderedQty, inTransitQty),
                affectedLines,
                purchaseLines.stream()
                        .map(line -> new PurchaseOrderRef(
                                line.purchaseOrderId(),
                                line.poNumber(),
                                line.supplierId(),
                                line.supplierCode(),
                                line.supplierName(),
                                line.status(),
                                line.expectedArrivalDate(),
                                line.openQty()
                        ))
                        .toList()
        );
    }

    private static AffectedLine toAffectedLine(
            ApprovedLineSupply line,
            SupplyStatus supplyStatus,
            CustomerNameProjection customer,
            Map<Long, OpenPurchaseLineProjection> openPurchaseById
    ) {
        return new AffectedLine(
                line.salesOrderId(),
                line.soNumber(),
                line.salesOrderLineId(),
                line.lineNo(),
                line.customerId(),
                customer.customerCode(),
                customer.customerName(),
                line.deliveryDate(),
                line.remainingQty(),
                line.unplannedQty(),
                supplyStatus,
                line.purchaseOrders().stream()
                        .filter(po -> PurchaseStatusRules.isOpen(po.status(), po.lineStatus()))
                        .map(po -> toPurchaseOrderRef(po, openPurchaseById.get(po.purchaseOrderId())))
                        .toList()
        );
    }

    //openPurchase 正常不會是 null；萬一對不到，供應商留空，其他欄位照常
    private static PurchaseOrderRef toPurchaseOrderRef(
            LinkedPurchaseOrder po,
            OpenPurchaseLineProjection openPurchase
    ) {
        return new PurchaseOrderRef(
                po.purchaseOrderId(),
                po.poNumber(),
                openPurchase == null ? null : openPurchase.supplierId(),
                openPurchase == null ? null : openPurchase.supplierCode(),
                openPurchase == null ? null : openPurchase.supplierName(),
                po.status(),
                po.expectedArrivalDate(),
                po.baseQty().subtract(po.receivedQty())
        );
    }

    private static BigDecimal sumOpenQty(
            List<OpenPurchaseLineProjection> lines,
            Predicate<OpenPurchaseLineProjection> condition
    ) {
        return lines.stream()
                .filter(condition)
                .map(OpenPurchaseLineProjection::openQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
