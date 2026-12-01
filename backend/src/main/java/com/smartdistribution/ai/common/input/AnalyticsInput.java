package com.smartdistribution.ai.common.input;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 儀表板四組分析的結果給 AI 看的格式；營運摘要的輸入與營運助理的工具結果共用這一套
 * 數字全部來自分析服務，AI 不需要也不能自己算；清單只取前幾筆並附總筆數
 * 每個可以點回系統的客戶、料號、供應商、單據都帶來源編號，對應這次 SourceCatalog 登記的 refId
 *
 * <p>JSON 欄位名稱用中文（@JsonProperty），而且名稱裡寫明範圍，例如「已接單未出貨合計（不分料號）」：
 * 模型只看得到 JSON，看不到 Java 註解；英文欄位名稱會被照抄到給人看的文字裡，
 * 範圍不清楚時也容易把全公司的數字接到單一料號上（營運摘要 v1～v5 的驗收報告）
 * 代碼也已經換成中文（InputLabels），模型沒有代碼可以照抄
 */
public final class AnalyticsInput {

    private AnalyticsInput() {
    }

    //本期與前期比較；變化率是小數，0.25 代表 25%；說明是算不出來的原因，有算出來時為 null
    public record Comparison(
            @JsonProperty("本期") BigDecimal current,
            @JsonProperty("前期") BigDecimal previous,
            @JsonProperty("變化") BigDecimal change,
            @JsonProperty("變化率") BigDecimal changeRate,
            @JsonProperty("說明") String note
    ) {
    }

    // ===== 接單與營收 =====

    public record Sales(
            @JsonProperty("指標（篩選範圍合計，不分客戶與料號）") List<Metric> metrics,
            @JsonProperty("準時交貨率（篩選範圍合計）") OnTimeDelivery onTimeDelivery,
            @JsonProperty("營收增加最多的客戶") List<Contribution> customerIncreases,
            @JsonProperty("營收減少最多的客戶") List<Contribution> customerDecreases,
            @JsonProperty("營收增加最多的料號") List<Contribution> itemIncreases,
            @JsonProperty("營收減少最多的料號") List<Contribution> itemDecreases,
            @JsonProperty("已接單未出貨合計（不分料號，以狀態基準日為準）") Backlog backlog
    ) {
    }

    public record Metric(
            @JsonProperty("名稱") String name,
            @JsonProperty("算法") String description,
            @JsonProperty("本期") BigDecimal current,
            @JsonProperty("前期") BigDecimal previous,
            @JsonProperty("變化") BigDecimal change,
            @JsonProperty("變化率") BigDecimal changeRate,
            @JsonProperty("說明") String note
    ) {
    }

    public record OnTimeDelivery(
            @JsonProperty("本期準時率") BigDecimal currentRate,
            @JsonProperty("本期說明") String currentNote,
            @JsonProperty("本期出貨明細數") long currentShippedLineCount,
            @JsonProperty("前期準時率") BigDecimal previousRate,
            @JsonProperty("前期說明") String previousNote,
            @JsonProperty("前期出貨明細數") long previousShippedLineCount
    ) {
    }

    public record Contribution(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("代碼") String code,
            @JsonProperty("名稱") String name,
            @JsonProperty("本期營收") BigDecimal currentRevenue,
            @JsonProperty("前期營收") BigDecimal previousRevenue,
            @JsonProperty("變化") BigDecimal change
    ) {
    }

    public record Backlog(
            @JsonProperty("金額") BigDecimal amount,
            @JsonProperty("明細數") int lineCount,
            @JsonProperty("已過交期金額") BigDecimal overdueAmount,
            @JsonProperty("已過交期明細數") int overdueLineCount,
            //還沒有著落或來不及備齊的金額
            @JsonProperty("缺料影響金額") BigDecimal shortageImpactAmount,
            @JsonProperty("缺料影響明細數") int shortageImpactLineCount,
            @JsonProperty("依供應狀態分類") List<SupplyStatusAmount> bySupplyStatus
    ) {
    }

    public record SupplyStatusAmount(
            @JsonProperty("供應狀態") String status,
            @JsonProperty("金額") BigDecimal amount,
            @JsonProperty("明細數") int lineCount
    ) {
    }

    // ===== 缺貨與採購 =====

    public record Shortage(
            @JsonProperty("有風險的料號總數") int totalItemCount,
            //依最早交期排序
            @JsonProperty("有風險的料號（只列前幾個）") List<ShortageItem> items,
            @JsonProperty("供應商總數") int totalSupplierCount,
            //準時到貨率最低的幾家
            @JsonProperty("供應商表現（最近六個月，不代表供應哪個料號）") List<SupplierPerformance> suppliers
    ) {
    }

    public record ShortageItem(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("料號") String code,
            @JsonProperty("名稱") String name,
            @JsonProperty("單位") String unit,
            @JsonProperty("風險") List<String> risks,
            @JsonProperty("最早交期") LocalDate earliestDeliveryDate,
            @JsonProperty("可用量") BigDecimal availableQty,
            @JsonProperty("安全庫存") BigDecimal safetyStockQty,
            @JsonProperty("再訂購點") BigDecimal reorderPoint,
            @JsonProperty("可支撐天數") BigDecimal coverageDays,
            @JsonProperty("可支撐天數說明") String coverageNote,
            @JsonProperty("平均採購週期天數") BigDecimal averageLeadTimeDays,
            @JsonProperty("平均採購週期說明") String leadTimeNote,
            @JsonProperty("尚待規劃") BigDecimal unplannedQty,
            @JsonProperty("已規劃未下單") BigDecimal plannedNotOrderedQty,
            @JsonProperty("採購在途") BigDecimal inTransitQty,
            @JsonProperty("受影響的訂單明細數") int affectedLineCount,
            @JsonProperty("受影響的訂單（只列前幾張）") List<AffectedSalesOrder> affectedSalesOrders,
            @JsonProperty("這個料號的採購單（只列前幾張）") List<RelatedPurchaseOrder> purchaseOrders
    ) {
    }

    //附上單號：只有來源編號時，模型會把 SO:345 寫進給人看的文字
    public record AffectedSalesOrder(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("單號") String soNumber
    ) {
    }

    //料號與供應商的對應只有這裡有
    public record RelatedPurchaseOrder(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("單號") String poNumber,
            @JsonProperty("供應商來源編號") String supplierRefId,
            @JsonProperty("供應商") String supplierName,
            @JsonProperty("狀態") String status,
            @JsonProperty("預計到貨日") LocalDate expectedArrivalDate,
            @JsonProperty("未到數量") BigDecimal openQty
    ) {
    }

    public record SupplierPerformance(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("代碼") String code,
            @JsonProperty("名稱") String name,
            @JsonProperty("準時到貨率") BigDecimal onTimeRate,
            @JsonProperty("準時到貨率說明") String onTimeNote,
            @JsonProperty("平均採購週期天數") BigDecimal averageLeadTimeDays,
            @JsonProperty("收貨異常率") BigDecimal exceptionRate,
            @JsonProperty("逾期採購單數") int overduePurchaseOrderCount
    ) {
    }

    // ===== 交易降溫 =====

    public record CustomerCooling(
            @JsonProperty("交易降溫客戶總數") int totalCount,
            //依等級與平均月營收排序
            @JsonProperty("交易降溫客戶（只列前幾位）") List<CoolingCustomer> customers
    ) {
    }

    public record CoolingCustomer(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("代碼") String code,
            @JsonProperty("名稱") String name,
            @JsonProperty("等級") String level,
            @JsonProperty("上次交易日") LocalDate lastTradeDate,
            @JsonProperty("距上次交易天數") long daysSinceLastTrade,
            @JsonProperty("平均交易週期天數") BigDecimal averageCycleDays,
            @JsonProperty("交易週期倍數") BigDecimal cycleRatio,
            @JsonProperty("平均月營收") BigDecimal averageMonthlyRevenue,
            @JsonProperty("這個客戶的訂單數") Comparison orderCount,
            @JsonProperty("這個客戶的接單額") Comparison orderAmount,
            @JsonProperty("這個客戶的營收") Comparison revenue,
            @JsonProperty("這個客戶的缺料明細數") int shortageLineCount,
            @JsonProperty("這個客戶的取消次數") int cancellationCount,
            @JsonProperty("這個客戶的延遲出貨明細數") int lateShipmentLineCount
    ) {
    }

    // ===== 應收與逾期 =====

    public record Receivable(
            @JsonProperty("應收總額") BigDecimal totalAmount,
            @JsonProperty("未收金額") BigDecimal outstandingAmount,
            @JsonProperty("7 天內到期筆數") int dueSoonCount,
            @JsonProperty("7 天內到期金額") BigDecimal dueSoonAmount,
            @JsonProperty("逾期筆數") int overdueCount,
            @JsonProperty("逾期金額") BigDecimal overdueAmount,
            @JsonProperty("帳齡") List<AgingGroup> aging,
            @JsonProperty("逾期金額最高的應收（只列前幾筆）") List<OverdueReceivable> topOverdue
    ) {
    }

    public record AgingGroup(
            @JsonProperty("帳齡") String bucket,
            @JsonProperty("筆數") int count,
            @JsonProperty("未收金額") BigDecimal outstandingAmount
    ) {
    }

    public record OverdueReceivable(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("單號") String receivableNumber,
            @JsonProperty("客戶來源編號") String customerRefId,
            //只給來源編號時，模型會用編號稱呼客戶，例如「（CUSTOMER:12）」
            @JsonProperty("客戶") String customerName,
            @JsonProperty("到期日") LocalDate dueDate,
            @JsonProperty("逾期天數") long daysPastDue,
            @JsonProperty("未收金額") BigDecimal outstandingAmount
    ) {
    }
}
