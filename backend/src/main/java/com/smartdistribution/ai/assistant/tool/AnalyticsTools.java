package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.assistant.tool.ToolResults.CoolingResult;
import com.smartdistribution.ai.assistant.tool.ToolResults.Period;
import com.smartdistribution.ai.assistant.tool.ToolResults.ReceivableResult;
import com.smartdistribution.ai.assistant.tool.ToolResults.SalesResult;
import com.smartdistribution.ai.assistant.tool.ToolResults.ShortageResult;
import com.smartdistribution.ai.common.input.AnalyticsInputMapper;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.cooling.service.CoolingAnalyticsService;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.receivable.service.ReceivableAnalyticsService;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.sales.service.SalesAnalyticsService;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.analytics.shortage.service.ShortageAnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * 營運助理的分析工具：包裝儀表板的四組分析，回傳和營運摘要相同的格式
 * 在發問者的請求執行緒執行，權限由各分析服務自己檢查；被擋下或參數不對時丟出的例外，由 ToolErrorProcessor 轉成給模型看的訊息
 */
@Component
@RequiredArgsConstructor
public class AnalyticsTools {

    private final SalesAnalyticsService salesAnalyticsService;
    private final ShortageAnalyticsService shortageAnalyticsService;
    private final CoolingAnalyticsService coolingAnalyticsService;
    private final ReceivableAnalyticsService receivableAnalyticsService;
    private final AnalyticsInputMapper analyticsInputMapper;
    private final SourceCodeResolver sourceCodeResolver;

    @Tool(description = """
            接單與營收分析：本期和前期的營收、接單、取消等指標比較、準時交貨率、\
            營收增加與減少最多的客戶與料號、已接單未出貨的合計。問營收、接單或業績的變化時先用這個
            """)
    public SalesResult getSalesAnalysis(
            @ToolParam(description = ToolParams.FROM, required = false) String from,
            @ToolParam(description = ToolParams.TO, required = false) String to,
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            @ToolParam(description = ToolParams.ITEM, required = false) String itemCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        SalesAnalysisResponse analysis = salesAnalyticsService.findSalesAnalysis(
                ToolParams.dateOf(from),
                ToolParams.dateOf(to),
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                sourceCodeResolver.itemIdOf(itemCode, turn.catalog()),
                null
        );

        SalesResult result = new SalesResult(
                Period.of(analysis.period()),
                analyticsInputMapper.toSales(analysis, turn.catalog())
        );
        turn.record(
                "接單與營收",
                ToolParams.arguments("起日", from, "迄日", to, "客戶", customerCode, "料號", itemCode),
                result
        );
        return result;
    }

    @Tool(description = """
            缺貨與採購：有缺貨風險的料號、受影響的訂單、這個料號還沒結的採購單與供應商，以及供應商表現。\
            以今天為準，不受期間影響。料號由哪家供應商供應，只看這個料號的採購單
            """)
    public ShortageResult getShortageAnalysis(
            @ToolParam(description = ToolParams.ITEM, required = false) String itemCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        ShortageAnalysisResponse analysis = shortageAnalyticsService.findShortageAnalysis(
                sourceCodeResolver.itemIdOf(itemCode, turn.catalog())
        );

        ShortageResult result = new ShortageResult(
                analysis.asOf(),
                analyticsInputMapper.toShortage(analysis, turn.catalog())
        );
        turn.record("缺貨與採購", ToolParams.arguments("料號", itemCode), result);
        return result;
    }

    @Tool(description = """
            交易降溫：距上次下單已經超過平常交易週期的客戶，附這個客戶本期與前期的訂單、營收與取消。\
            以今天為準。客戶沒有出現在結果裡，代表它沒有交易降溫
            """)
    public CoolingResult getCustomerCooling(
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        //和總覽、營運摘要相同：以今天為準，期間用預設的本月至今
        CoolingAnalysisResponse analysis = coolingAnalyticsService.findCoolingAnalysis(
                null,
                null,
                null,
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                null
        );

        CoolingResult result = new CoolingResult(
                analysis.asOf(),
                analyticsInputMapper.toCooling(analysis, turn.catalog())
        );
        turn.record("交易降溫", ToolParams.arguments("客戶", customerCode), result);
        return result;
    }

    @Tool(description = """
            應收與逾期：應收總額、未收金額、7 天內到期、逾期金額、帳齡，以及逾期金額最高的應收。以今天為準
            """)
    public ReceivableResult getReceivableAnalysis(
            @ToolParam(description = ToolParams.CUSTOMER, required = false) String customerCode,
            ToolContext toolContext
    ) {
        AssistantTurnContext turn = AssistantTurnContext.of(toolContext);
        ReceivableAnalysisResponse analysis = receivableAnalyticsService.findReceivableAnalysis(
                sourceCodeResolver.customerIdOf(customerCode, turn.catalog()),
                null
        );

        ReceivableResult result = new ReceivableResult(
                analysis.asOf(),
                analyticsInputMapper.toReceivable(analysis, turn.catalog())
        );
        turn.record("應收與逾期", ToolParams.arguments("客戶", customerCode), result);
        return result;
    }
}
