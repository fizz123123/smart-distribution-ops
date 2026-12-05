package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.assistant.tool.ToolResults.BacklogLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.BacklogSources;
import com.smartdistribution.ai.assistant.tool.ToolResults.CancellationLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.CancellationSources;
import com.smartdistribution.ai.assistant.tool.ToolResults.NewOrderLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.NewOrderSources;
import com.smartdistribution.ai.assistant.tool.ToolResults.Period;
import com.smartdistribution.ai.assistant.tool.ToolResults.RevenueLine;
import com.smartdistribution.ai.assistant.tool.ToolResults.RevenueSources;
import com.smartdistribution.ai.common.input.InputLabels;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.analytics.common.dto.response.AnalyticsPeriodResponse;
import com.smartdistribution.analytics.common.service.AnalyticsPeriod;
import com.smartdistribution.analytics.sales.dto.response.BacklogSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.CancellationSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.NewOrderSourceResponse;
import com.smartdistribution.analytics.sales.dto.response.RevenueSourceResponse;
import com.smartdistribution.analytics.sales.service.SalesAnalyticsService;
import com.smartdistribution.shared.web.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * 營運助理的明細工具：接單與營收的四種來源明細，和儀表板下鑽看到的相同
 * 只取前幾筆並附總筆數：控制 token，也讓模型知道還有多少沒列出；單價與業務姓名不帶出去
 */
@Component
@RequiredArgsConstructor
public class SalesSourceTools {

    //只取前 10 筆，回傳時附總筆數
    private static final Pageable FIRST_10_LINES = PageRequest.of(0, 10);

    private final SalesAnalyticsService salesAnalyticsService;
    private final SourceCodeResolver sourceCodeResolver;
    private final Clock clock;

    @Tool(description = """
            期間內每一筆出貨的明細，也就是營收從哪些出貨來的；新到舊只列前 10 筆並附總筆數。\
            要追某個客戶或料號的營收是哪些出貨時用
            """)
    public RevenueSources getRevenueSources(
            @ToolParam(description = ToolParams.FROM, required = false) String from,
            @ToolParam(description = ToolParams.TO, required = false) String to,
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            @ToolParam(description = ToolParams.ITEM, required = false) String itemCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        AnalyticsPeriod period = periodOf(from, to);
        PageResponse<RevenueSourceResponse> page = salesAnalyticsService.findRevenueSources(
                period.from(),
                period.to(),
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                sourceCodeResolver.itemIdOf(itemCode, turn.catalog()),
                null,
                FIRST_10_LINES
        );

        RevenueSources result = new RevenueSources(
                Period.of(AnalyticsPeriodResponse.from(period)),
                page.totalElements(),
                page.content().stream().map(source -> toRevenueLine(source, turn.catalog())).toList()
        );
        turn.record(
                "出貨明細",
                ToolParams.arguments("起日", from, "迄日", to, "客戶", customerCode, "料號", itemCode),
                result
        );
        return result;
    }

    @Tool(description = """
            期間內核准的訂單，也就是新增接單從哪些訂單來的；新到舊只列前 10 張並附總張數
            """)
    public NewOrderSources getNewOrderSources(
            @ToolParam(description = ToolParams.FROM, required = false) String from,
            @ToolParam(description = ToolParams.TO, required = false) String to,
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            @ToolParam(description = ToolParams.ITEM, required = false) String itemCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        AnalyticsPeriod period = periodOf(from, to);
        PageResponse<NewOrderSourceResponse> page = salesAnalyticsService.findNewOrderSources(
                period.from(),
                period.to(),
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                sourceCodeResolver.itemIdOf(itemCode, turn.catalog()),
                null,
                FIRST_10_LINES
        );

        NewOrderSources result = new NewOrderSources(
                Period.of(AnalyticsPeriodResponse.from(period)),
                page.totalElements(),
                page.content().stream().map(source -> toNewOrderLine(source, turn.catalog())).toList()
        );
        turn.record(
                "新增接單明細",
                ToolParams.arguments("起日", from, "迄日", to, "客戶", customerCode, "料號", itemCode),
                result
        );
        return result;
    }

    @Tool(description = """
            期間內核准取消的明細；新到舊只列前 10 筆並附總筆數。要追取消為什麼變多、取消了哪些訂單時用
            """)
    public CancellationSources getCancellationSources(
            @ToolParam(description = ToolParams.FROM, required = false) String from,
            @ToolParam(description = ToolParams.TO, required = false) String to,
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            @ToolParam(description = ToolParams.ITEM, required = false) String itemCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        AnalyticsPeriod period = periodOf(from, to);
        PageResponse<CancellationSourceResponse> page = salesAnalyticsService.findCancellationSources(
                period.from(),
                period.to(),
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                sourceCodeResolver.itemIdOf(itemCode, turn.catalog()),
                null,
                FIRST_10_LINES
        );

        CancellationSources result = new CancellationSources(
                Period.of(AnalyticsPeriodResponse.from(period)),
                page.totalElements(),
                page.content().stream().map(source -> toCancellationLine(source, turn.catalog())).toList()
        );
        turn.record(
                "核准取消明細",
                ToolParams.arguments("起日", from, "迄日", to, "客戶", customerCode, "料號", itemCode),
                result
        );
        return result;
    }

    @Tool(description = """
            還沒出貨的訂單明細，附供應狀態；依交期只列前 10 筆並附總筆數。以今天為準，不受期間影響
            """)
    public BacklogSources getBacklogSources(
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            @ToolParam(description = ToolParams.ITEM, required = false) String itemCode,
            @ToolParam(description = "true 只看已經過了交期的；不帶就是全部", required = false) Boolean overdueOnly,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        PageResponse<BacklogSourceResponse> page = salesAnalyticsService.findBacklogSources(
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                sourceCodeResolver.itemIdOf(itemCode, turn.catalog()),
                null,
                null,
                Boolean.TRUE.equals(overdueOnly),
                FIRST_10_LINES
        );

        BacklogSources result = new BacklogSources(
                LocalDate.now(clock),
                page.totalElements(),
                page.content().stream().map(source -> toBacklogLine(source, turn.catalog())).toList()
        );
        turn.record(
                "未出貨明細",
                ToolParams.arguments("客戶", customerCode, "料號", itemCode, "只看逾期", overdueOnly),
                result
        );
        return result;
    }

    //規則和儀表板相同；期間不合法時丟出的 BusinessException 會交回模型
    private AnalyticsPeriod periodOf(String from, String to) {
        return AnalyticsPeriod.resolve(ToolParams.dateOf(from), ToolParams.dateOf(to), LocalDate.now(clock));
    }

    private static RevenueLine toRevenueLine(RevenueSourceResponse source, SourceCatalog catalog) {
        return new RevenueLine(
                source.shipmentDate(),
                catalog.register(SourceType.RECEIVABLE, source.receivableId(), source.receivableNumber(), null),
                source.receivableNumber(),
                source.doNumber(),
                catalog.register(SourceType.SALES_ORDER, source.salesOrderId(), source.soNumber(), null),
                source.soNumber(),
                catalog.register(
                        SourceType.CUSTOMER, source.customerId(), source.customerCode(), source.customerName()
                ),
                source.customerName(),
                catalog.register(SourceType.ITEM, source.companyItemId(), source.itemCode(), source.itemName()),
                source.itemName(),
                source.quantity(),
                InputLabels.unitOf(source.unit()),
                source.amount()
        );
    }

    private static NewOrderLine toNewOrderLine(NewOrderSourceResponse source, SourceCatalog catalog) {
        return new NewOrderLine(
                source.approvedDate(),
                catalog.register(SourceType.SALES_ORDER, source.salesOrderId(), source.soNumber(), null),
                source.soNumber(),
                catalog.register(
                        SourceType.CUSTOMER, source.customerId(), source.customerCode(), source.customerName()
                ),
                source.customerName(),
                source.amount()
        );
    }

    private static CancellationLine toCancellationLine(CancellationSourceResponse source, SourceCatalog catalog) {
        return new CancellationLine(
                source.approvedDate(),
                source.cancellationNumber(),
                catalog.register(SourceType.SALES_ORDER, source.salesOrderId(), source.soNumber(), null),
                source.soNumber(),
                catalog.register(
                        SourceType.CUSTOMER, source.customerId(), source.customerCode(), source.customerName()
                ),
                source.customerName(),
                catalog.register(SourceType.ITEM, source.companyItemId(), source.itemCode(), source.itemName()),
                source.itemName(),
                source.quantity(),
                InputLabels.unitOf(source.unit()),
                source.amount()
        );
    }

    private static BacklogLine toBacklogLine(BacklogSourceResponse source, SourceCatalog catalog) {
        return new BacklogLine(
                catalog.register(SourceType.SALES_ORDER, source.salesOrderId(), source.soNumber(), null),
                source.soNumber(),
                catalog.register(
                        SourceType.CUSTOMER, source.customerId(), source.customerCode(), source.customerName()
                ),
                source.customerName(),
                catalog.register(SourceType.ITEM, source.companyItemId(), source.itemCode(), source.itemName()),
                source.itemName(),
                source.deliveryDate(),
                source.remainingQuantity(),
                InputLabels.unitOf(source.unit()),
                source.amount(),
                InputLabels.of(source.supplyStatus()),
                source.overdue()
        );
    }
}
