package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.assistant.tool.ToolResults.FoundCustomer;
import com.smartdistribution.ai.assistant.tool.ToolResults.FoundCustomers;
import com.smartdistribution.ai.assistant.tool.ToolResults.FoundItem;
import com.smartdistribution.ai.assistant.tool.ToolResults.FoundItems;
import com.smartdistribution.ai.assistant.tool.ToolResults.LinkedPurchaseOrder;
import com.smartdistribution.ai.assistant.tool.ToolResults.SalesOrderLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.SalesOrderResult;
import com.smartdistribution.ai.assistant.tool.ToolResults.Supply;
import com.smartdistribution.ai.common.input.InputLabels;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.analytics.common.service.PurchaseStatusRules;
import com.smartdistribution.masterdata.common.MasterDataStatus;
import com.smartdistribution.masterdata.companyitem.dto.response.CompanyItemSummaryResponse;
import com.smartdistribution.masterdata.companyitem.service.CompanyItemService;
import com.smartdistribution.masterdata.customer.dto.response.CustomerResponse;
import com.smartdistribution.masterdata.customer.service.CustomerService;
import com.smartdistribution.sales.dto.response.SalesOrderDetailResponse;
import com.smartdistribution.sales.dto.response.SalesOrderSummaryResponse;
import com.smartdistribution.sales.service.SalesOrderService;
import com.smartdistribution.sales.service.SalesOrderSupplyQuantities;
import com.smartdistribution.shared.web.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * 營運助理的查詢工具：依名稱找客戶與料號，拿到來源編號後才能用其他工具；以及查一張訂單的詳情
 * 主檔查詢只帶出代碼與名稱，聯絡資料不帶；訂單詳情不帶單價、聯絡人、地址與業務姓名
 */
@Component
@RequiredArgsConstructor
public class LookupTools {

    //只取前 5 筆，回傳時附總筆數
    private static final Pageable FIRST_5_MATCHES = PageRequest.of(0, 5);

    private final CustomerService customerService;
    private final CompanyItemService companyItemService;
    private final SalesOrderService salesOrderService;

    @Tool(description = """
            依名稱或代碼找客戶，拿到客戶的來源編號；問到具體的客戶時先用這個，再用來源編號查其他資料。\
            只找啟用中的客戶，最多列 5 位
            """)
    public FoundCustomers findCustomers(
            @ToolParam(description = "客戶名稱或代碼的一部分，例如「宏達」") String keyword,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        PageResponse<CustomerResponse> page = customerService.findCustomers(
                keyword,
                MasterDataStatus.ACTIVE,
                FIRST_5_MATCHES
        );

        FoundCustomers result = new FoundCustomers(
                page.totalElements(),
                page.content().stream().map(customer -> toFoundCustomer(customer, turn.catalog())).toList()
        );
        turn.record("依名稱找客戶", ToolParams.arguments("關鍵字", keyword), result);
        return result;
    }

    @Tool(description = """
            依名稱或料號找料號，拿到料號的來源編號；問到具體的料號時先用這個，再用來源編號查其他資料。\
            只找啟用中的料號，最多列 5 個
            """)
    public FoundItems findItems(
            @ToolParam(description = "料號名稱或料號的一部分，例如「PU 管墊」") String keyword,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        PageResponse<CompanyItemSummaryResponse> page = companyItemService.findCompanyItems(
                keyword,
                MasterDataStatus.ACTIVE,
                FIRST_5_MATCHES
        );

        FoundItems result = new FoundItems(
                page.totalElements(),
                page.content().stream().map(item -> toFoundItem(item, turn.catalog())).toList()
        );
        turn.record("依名稱找料號", ToolParams.arguments("關鍵字", keyword), result);
        return result;
    }

    @Tool(description = """
            查一張訂單（SO）：狀態、客戶、每一行的訂購、取消、出貨、預留與採購數量，以及這一行還沒結的採購單。\
            問某張訂單為什麼還沒出貨、還缺多少時用
            """)
    public SalesOrderResult getSalesOrder(
            @ToolParam(description = "訂單單號，例如 SO-000345") String salesOrder,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        SalesOrderDetailResponse detail = salesOrderService.findSalesOrder(salesOrderIdOf(salesOrder, turn.catalog()));

        SalesOrderResult result = toSalesOrder(detail, turn.catalog());
        turn.record("訂單詳情", ToolParams.arguments("訂單", salesOrder), result);
        return result;
    }

    //先查這一輪的來源清單；清單裡沒有時，用訂單清單的關鍵字搜尋，取單號完全相同的那一張
    private Long salesOrderIdOf(String salesOrder, SourceCatalog catalog) {
        String value = salesOrder == null ? "" : salesOrder.strip();
        return catalog.find(value, SourceType.SALES_ORDER)
                .map(SourceReference::id)
                .orElseGet(() -> searchSalesOrder(value, salesOrder));
    }

    private Long searchSalesOrder(String value, String salesOrder) {
        return salesOrderService.findSalesOrders(value, null, null, FIRST_5_MATCHES).content().stream()
                .filter(order -> value.equalsIgnoreCase(order.soNumber()))
                .map(SalesOrderSummaryResponse::id)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("找不到單號「" + salesOrder + "」的訂單"));
    }

    private static FoundCustomer toFoundCustomer(CustomerResponse customer, SourceCatalog catalog) {
        return new FoundCustomer(
                catalog.register(SourceType.CUSTOMER, customer.id(), customer.customerCode(), customer.name()),
                customer.customerCode(),
                customer.name()
        );
    }

    private static FoundItem toFoundItem(CompanyItemSummaryResponse item, SourceCatalog catalog) {
        return new FoundItem(
                catalog.register(SourceType.ITEM, item.id(), item.itemCode(), item.name()),
                item.itemCode(),
                item.name(),
                item.baseUnit().getDisplayName()
        );
    }

    private static SalesOrderResult toSalesOrder(SalesOrderDetailResponse order, SourceCatalog catalog) {
        SalesOrderDetailResponse.CustomerRef customer = order.customer();

        return new SalesOrderResult(
                catalog.register(SourceType.SALES_ORDER, order.id(), order.soNumber(), null),
                order.soNumber(),
                InputLabels.of(order.status()),
                catalog.register(SourceType.CUSTOMER, customer.id(), customer.customerCode(), customer.name()),
                customer.name(),
                order.orderDate(),
                order.effectiveUntaxedAmount(),
                order.lines().stream().map(line -> toSalesOrderLine(line, catalog)).toList()
        );
    }

    //數量都用庫存基準單位，和供應數量同一個單位，模型才能直接比較
    private static SalesOrderLine toSalesOrderLine(SalesOrderDetailResponse.Line line, SourceCatalog catalog) {
        return new SalesOrderLine(
                line.lineNo(),
                catalog.register(SourceType.ITEM, line.companyItemId(), line.itemCode(), line.itemName()),
                line.itemCode(),
                line.itemName(),
                line.baseUnit().getDisplayName(),
                line.baseQty(),
                line.deliveryDate(),
                line.effectiveLineAmount(),
                line.supply() == null ? null : toSupply(line.supply(), catalog)
        );
    }

    private static Supply toSupply(SalesOrderSupplyQuantities.Supply supply, SourceCatalog catalog) {
        return new Supply(
                supply.cancelledQty(),
                supply.shippedQty(),
                supply.deliveringQty(),
                supply.reservedQty(),
                supply.plannedNotOrderedQty(),
                supply.inTransitQty(),
                supply.unplannedQty(),
                supply.purchaseOrders().stream()
                        .filter(po -> PurchaseStatusRules.isOpen(po.status(), po.lineStatus()))
                        .map(po -> new LinkedPurchaseOrder(
                                catalog.register(SourceType.PURCHASE_ORDER, po.purchaseOrderId(), po.poNumber(), null),
                                po.poNumber(),
                                InputLabels.purchaseOrderStatus(po.status()),
                                po.expectedArrivalDate(),
                                po.baseQty().subtract(po.receivedQty())
                        ))
                        .toList()
        );
    }
}
