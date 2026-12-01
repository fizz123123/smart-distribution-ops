package com.smartdistribution.ai.summary.mapper;

import com.smartdistribution.ai.common.input.AnalyticsInput;
import com.smartdistribution.ai.common.input.AnalyticsInputMapper;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.ai.summary.dto.request.GenerateOperationalSummaryRequest;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Filters;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput.Period;
import com.smartdistribution.analytics.common.service.AnalyticsPeriod;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 把儀表板四組分析的結果整理成營運摘要的輸入
 * 四個區塊交給 AnalyticsInputMapper（和營運助理共用），這裡只加上期間、包含的區塊與篩選條件
 */
@Component
@RequiredArgsConstructor
public class OperationalSummaryInputMapper {

    private final AnalyticsInputMapper analyticsInputMapper;

    /**
     * 整理輸入；沒有包含的區塊傳 null，輸入裡對應的區塊也是 null
     *
     * @param period 本期與前期
     * @param asOf 狀態型分析的基準日，也就是今天
     * @param request 前端帶的篩選條件
     * @param sections 這次包含的區塊，依產生者的分析權限決定
     * @param sales 接單與營收分析
     * @param shortage 缺貨與採購分析
     * @param cooling 交易降溫分析
     * @param receivable 應收與逾期分析
     * @return 給 AI 的輸入，含這次可以引用的來源清單
     */
    public OperationalSummaryInput toInput(
            AnalyticsPeriod period,
            LocalDate asOf,
            GenerateOperationalSummaryRequest request,
            List<SummarySection> sections,
            SalesAnalysisResponse sales,
            ShortageAnalysisResponse shortage,
            CoolingAnalysisResponse cooling,
            ReceivableAnalysisResponse receivable
    ) {
        SourceCatalog catalog = new SourceCatalog();

        AnalyticsInput.Sales salesInput = sales == null
                ? null
                : analyticsInputMapper.toSales(sales, catalog);
        AnalyticsInput.Shortage shortageInput = shortage == null
                ? null
                : analyticsInputMapper.toShortage(shortage, catalog);
        AnalyticsInput.CustomerCooling coolingInput = cooling == null
                ? null
                : analyticsInputMapper.toCooling(cooling, catalog);
        AnalyticsInput.Receivable receivableInput = receivable == null
                ? null
                : analyticsInputMapper.toReceivable(receivable, catalog);
        //篩選條件最後登記：同一個客戶或料號在分析裡出現過時，來源清單保留帶代碼與名稱的那一筆
        Filters filters = toFilters(request, catalog);

        return new OperationalSummaryInput(
                new Period(
                        period.from(),
                        period.to(),
                        period.previousFrom(),
                        period.previousTo(),
                        period.complete(),
                        asOf
                ),
                sections.stream().map(OperationalSummaryInputMapper::labelOf).toList(),
                filters,
                salesInput,
                shortageInput,
                coolingInput,
                receivableInput,
                catalog.references()
        );
    }

    //null 代表不篩選
    private static Filters toFilters(GenerateOperationalSummaryRequest request, SourceCatalog catalog) {
        String customerRefId = request.customerId() == null
                ? null
                : catalog.register(SourceType.CUSTOMER, request.customerId(), null, null);
        String itemRefId = request.companyItemId() == null
                ? null
                : catalog.register(SourceType.ITEM, request.companyItemId(), null, null);

        return new Filters(customerRefId, itemRefId, request.responsibleSalesUserId() != null);
    }

    //給 AI 看的區塊名稱，和儀表板的分頁名稱相同
    private static String labelOf(SummarySection section) {
        return switch (section) {
            case SALES -> "接單與營收";
            case SHORTAGE -> "缺貨與採購";
            case CUSTOMER_COOLING -> "交易降溫";
            case RECEIVABLE -> "應收與逾期";
        };
    }
}
