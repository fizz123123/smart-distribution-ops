package com.smartdistribution.ai.summary.input;

import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.analytics.common.dto.response.MetricComparison;
import com.smartdistribution.analytics.common.service.AnalyticsNote;
import com.smartdistribution.analytics.common.service.SupplyStatus;
import com.smartdistribution.analytics.cooling.service.CoolingLevel;
import com.smartdistribution.analytics.receivable.service.AgingBucket;
import com.smartdistribution.analytics.shortage.service.ShortageRisk;
import com.smartdistribution.masterdata.common.UnitOfMeasure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 營運摘要送給 AI 的輸入，轉成 JSON 放在使用者訊息裡，也原樣存進摘要紀錄
 * 數字全部來自儀表板的分析服務，AI 不需要也不能自己算；清單只取前幾筆並附總筆數
 * 每個可以點回系統的客戶、料號、供應商、單據都帶 refId，對應 sources 裡的一筆
 * 沒有包含的區塊為 null
 */
public record OperationalSummaryInput(
        Period period,
        List<SummarySection> includedSections, //這次包含的區塊；依產生者的分析權限決定，其他區塊為 null
        Filters filters,
        Sales sales,
        Shortage shortage,
        CustomerCooling customerCooling,
        Receivable receivable,
        List<SourceReference> sources
) {

    public record Period(
            LocalDate from, //本期
            LocalDate to,
            LocalDate previousFrom, //前期：緊接本期之前的等長期間
            LocalDate previousTo,
            boolean periodComplete, //迄日不晚於今天；迄日在未來時為 false，本期的數字還會增加
            LocalDate asOf //缺貨、交易降溫、應收這類狀態型分析的基準日，也就是產生摘要的那天
    ) {
    }

    public record Filters(
            String customerRefId, //只看這個客戶；null 代表全部
            String itemRefId, //只看這個料號；null 代表全部
            boolean responsibleSalesFiltered //是否只看某位業務負責的 SO；不送業務姓名
    ) {
    }

    // ===== 接單與營收 =====

    public record Sales(
            List<Metric> metrics,
            OnTimeDelivery onTimeDelivery,
            List<Contribution> customerIncreases, //營收增加最多的前三名客戶
            List<Contribution> customerDecreases,
            List<Contribution> itemIncreases, //營收增加最多的前三名料號
            List<Contribution> itemDecreases,
            Backlog backlog //已接單未出貨，以今天為準
    ) {
    }

    //本期與前期比較；changeRate 是小數，0.25 代表 25%；note 說明算不出來的原因
    public record Metric(
            String name,
            String description,
            BigDecimal current,
            BigDecimal previous,
            BigDecimal change,
            BigDecimal changeRate,
            AnalyticsNote note
    ) {
    }

    public record OnTimeDelivery(
            BigDecimal currentRate,
            AnalyticsNote currentNote,
            long currentShippedLineCount,
            BigDecimal previousRate,
            AnalyticsNote previousNote,
            long previousShippedLineCount
    ) {
    }

    public record Contribution(
            String refId,
            String code,
            String name,
            BigDecimal currentRevenue,
            BigDecimal previousRevenue,
            BigDecimal change
    ) {
    }

    public record Backlog(
            BigDecimal amount,
            int lineCount,
            BigDecimal overdueAmount,
            int overdueLineCount,
            BigDecimal shortageImpactAmount, //還沒有著落或來不及備齊的金額
            int shortageImpactLineCount,
            List<SupplyStatusAmount> bySupplyStatus
    ) {
    }

    public record SupplyStatusAmount(
            SupplyStatus status,
            BigDecimal amount,
            int lineCount
    ) {
    }

    // ===== 缺貨與採購 =====

    public record Shortage(
            int totalItemCount, //有風險的料號總數；items 只列前幾個
            List<ShortageItem> items, //依最早交期排序
            int totalSupplierCount,
            List<SupplierPerformance> suppliers //準時到貨率最低的幾家
    ) {
    }

    public record ShortageItem(
            String refId,
            String code,
            String name,
            UnitOfMeasure baseUnit, //以下數量都是這個單位
            List<ShortageRisk> risks,
            LocalDate earliestDeliveryDate,
            BigDecimal availableQty,
            BigDecimal safetyStockQty,
            BigDecimal reorderPoint, //建議再訂購點
            BigDecimal coverageDays, //可支撐天數
            AnalyticsNote coverageNote,
            BigDecimal averageLeadTimeDays, //平均採購週期
            AnalyticsNote leadTimeNote,
            BigDecimal unplannedQty, //尚待規劃
            BigDecimal plannedNotOrderedQty, //已規劃未下單
            BigDecimal inTransitQty, //採購在途
            int affectedLineCount, //受影響的 SO 明細數
            List<String> affectedSalesOrderRefIds, //受影響的 SO，最多幾張
            List<String> purchaseOrderRefIds //相關的 PO，最多幾張
    ) {
    }

    public record SupplierPerformance(
            String refId,
            String code,
            String name,
            BigDecimal onTimeRate,
            AnalyticsNote onTimeNote,
            BigDecimal averageLeadTimeDays,
            BigDecimal exceptionRate, //收貨異常率
            int overduePurchaseOrderCount
    ) {
    }

    // ===== 交易降溫 =====

    public record CustomerCooling(
            int totalCount, //HIGH、MEDIUM 的客戶總數；customers 只列前幾位
            List<CoolingCustomer> customers //依等級與平均月營收排序
    ) {
    }

    public record CoolingCustomer(
            String refId,
            String code,
            String name,
            CoolingLevel level,
            LocalDate lastTradeDate,
            long daysSinceLastTrade,
            BigDecimal averageCycleDays, //歷史平均交易週期
            BigDecimal cycleRatio, //距上次交易天數 ÷ 平均週期
            BigDecimal averageMonthlyRevenue,
            MetricComparison orderCount, //補充證據：本期與前期
            MetricComparison orderAmount,
            MetricComparison revenue,
            int shortageLineCount,
            int cancellationCount,
            int lateShipmentLineCount
    ) {
    }

    // ===== 應收與逾期 =====

    public record Receivable(
            BigDecimal totalAmount,
            BigDecimal outstandingAmount,
            int dueSoonCount, //7 天內到期
            BigDecimal dueSoonAmount,
            int overdueCount,
            BigDecimal overdueAmount,
            List<AgingGroup> aging,
            List<OverdueReceivable> topOverdue //逾期未收金額最高的幾筆
    ) {
    }

    public record AgingGroup(
            AgingBucket bucket,
            int count,
            BigDecimal outstandingAmount
    ) {
    }

    public record OverdueReceivable(
            String refId,
            String receivableNumber,
            String customerRefId,
            LocalDate dueDate,
            long daysPastDue,
            BigDecimal outstandingAmount
    ) {
    }
}
