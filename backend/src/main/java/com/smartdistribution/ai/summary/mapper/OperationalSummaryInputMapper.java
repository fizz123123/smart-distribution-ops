package com.smartdistribution.ai.summary.mapper;

import com.smartdistribution.ai.common.input.AnalyticsInput;
import com.smartdistribution.ai.common.input.AnalyticsInputMapper;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceType;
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
     * @param filters 篩選條件，客戶與料號已經讀出代碼與名稱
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
            SummaryFilters filters,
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
        Filters filtersInput = toFilters(filters, catalog);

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
                filtersInput,
                salesInput,
                shortageInput,
                coolingInput,
                receivableInput,
                catalog.references()
        );
    }

    //null 代表不篩選
    private static Filters toFilters(SummaryFilters filters, SourceCatalog catalog) {
        return new Filters(
                registerTarget(SourceType.CUSTOMER, filters.customer(), catalog),
                registerTarget(SourceType.ITEM, filters.item(), catalog),
                filters.responsibleSalesFiltered()
        );
    }

    private static Filters.Target registerTarget(SourceType type, FilterTarget target, SourceCatalog catalog) {
        if (target == null) {
            return null;
        }

        String code = catalog.register(type, target.id(), target.code(), target.name());
        return new Filters.Target(code, target.name());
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

    /**
     * 摘要的篩選條件；客戶與料號由呼叫端讀出代碼與名稱，登記成可以引用的來源
     *
     * @param customer 只看這個客戶；null 代表不篩選
     * @param item 只看這個料號；null 代表不篩選
     * @param responsibleSalesFiltered 是否只看某位業務負責的訂單；不送業務姓名
     */
    public record SummaryFilters(FilterTarget customer, FilterTarget item, boolean responsibleSalesFiltered) {

        //不篩選
        public static final SummaryFilters NONE = new SummaryFilters(null, null, false);
    }

    /**
     * 篩選的客戶或料號
     *
     * @param id 資料的 ID
     * @param code 客戶代碼或公司料號
     * @param name 名稱
     */
    public record FilterTarget(Long id, String code, String name) {
    }
}
