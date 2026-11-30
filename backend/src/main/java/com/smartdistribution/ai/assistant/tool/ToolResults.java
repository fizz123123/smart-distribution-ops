package com.smartdistribution.ai.assistant.tool;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartdistribution.ai.common.input.AnalyticsInput;
import com.smartdistribution.analytics.common.dto.response.AnalyticsPeriodResponse;
import com.smartdistribution.analytics.common.service.AnalyticsPeriod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 工具回傳給 AI 的格式，Spring AI 轉成 JSON 當成工具結果送給模型
 * 和營運摘要的輸入同一套原則：JSON 欄位用中文並寫明範圍、代碼翻成中文、每個對象帶來源編號；
 * 四組分析直接沿用 AnalyticsInput。不放聯絡資料、單價與員工姓名
 */
public final class ToolResults {

    private ToolResults() {
    }

    //期間型查詢實際使用的本期與前期
    public record Period(
            @JsonProperty("本期起日") LocalDate from,
            @JsonProperty("本期迄日") LocalDate to,
            @JsonProperty("前期起日") LocalDate previousFrom,
            @JsonProperty("前期迄日") LocalDate previousTo,
            //迄日在未來時為 false，本期的數字還會增加
            @JsonProperty("本期已結束") boolean periodComplete
    ) {

        static Period of(AnalyticsPeriodResponse period) {
            return new Period(
                    period.from(),
                    period.to(),
                    period.previousFrom(),
                    period.previousTo(),
                    period.periodComplete()
            );
        }

        static Period of(AnalyticsPeriod period) {
            return new Period(
                    period.from(),
                    period.to(),
                    period.previousFrom(),
                    period.previousTo(),
                    period.complete()
            );
        }
    }

    // ===== 查詢 =====

    public record FoundCustomers(
            @JsonProperty("符合的客戶總數") long totalCount,
            @JsonProperty("符合的客戶（只列前幾位）") List<FoundCustomer> customers
    ) {
    }

    public record FoundCustomer(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("代碼") String code,
            @JsonProperty("名稱") String name
    ) {
    }

    public record FoundItems(
            @JsonProperty("符合的料號總數") long totalCount,
            @JsonProperty("符合的料號（只列前幾個）") List<FoundItem> items
    ) {
    }

    public record FoundItem(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("料號") String code,
            @JsonProperty("名稱") String name,
            @JsonProperty("單位") String unit
    ) {
    }

    // ===== 四組分析：沿用營運摘要的格式 =====

    public record SalesResult(
            @JsonProperty("期間") Period period,
            @JsonProperty("接單與營收") AnalyticsInput.Sales sales
    ) {
    }

    public record ShortageResult(
            @JsonProperty("狀態基準日") LocalDate asOf,
            @JsonProperty("缺貨與採購") AnalyticsInput.Shortage shortage
    ) {
    }

    public record CoolingResult(
            @JsonProperty("狀態基準日") LocalDate asOf,
            @JsonProperty("交易降溫") AnalyticsInput.CustomerCooling cooling
    ) {
    }

    public record ReceivableResult(
            @JsonProperty("狀態基準日") LocalDate asOf,
            @JsonProperty("應收與逾期") AnalyticsInput.Receivable receivable
    ) {
    }

    // ===== 接單與營收的明細 =====

    public record RevenueSources(
            @JsonProperty("期間") Period period,
            @JsonProperty("出貨明細總筆數") long totalCount,
            @JsonProperty("出貨明細（新到舊，只列前幾筆）") List<RevenueLine> lines
    ) {
    }

    public record RevenueLine(
            @JsonProperty("出貨日") LocalDate shipmentDate,
            @JsonProperty("應收來源編號") String receivableRefId,
            @JsonProperty("應收單號") String receivableNumber,
            @JsonProperty("出貨單號") String doNumber,
            @JsonProperty("訂單來源編號") String salesOrderRefId,
            @JsonProperty("訂單單號") String soNumber,
            @JsonProperty("客戶來源編號") String customerRefId,
            @JsonProperty("客戶") String customerName,
            @JsonProperty("料號來源編號") String itemRefId,
            @JsonProperty("料號名稱") String itemName,
            @JsonProperty("數量") BigDecimal quantity,
            @JsonProperty("單位") String unit,
            @JsonProperty("未稅金額") BigDecimal amount
    ) {
    }

    public record NewOrderSources(
            @JsonProperty("期間") Period period,
            @JsonProperty("新增核准訂單總張數") long totalCount,
            @JsonProperty("新增核准訂單（新到舊，只列前幾張）") List<NewOrderLine> orders
    ) {
    }

    public record NewOrderLine(
            @JsonProperty("核准日") LocalDate approvedDate,
            @JsonProperty("訂單來源編號") String salesOrderRefId,
            @JsonProperty("訂單單號") String soNumber,
            @JsonProperty("客戶來源編號") String customerRefId,
            @JsonProperty("客戶") String customerName,
            @JsonProperty("未稅金額") BigDecimal amount
    ) {
    }

    public record CancellationSources(
            @JsonProperty("期間") Period period,
            @JsonProperty("核准取消明細總筆數") long totalCount,
            @JsonProperty("核准取消明細（新到舊，只列前幾筆）") List<CancellationLine> lines
    ) {
    }

    public record CancellationLine(
            @JsonProperty("核准日") LocalDate approvedDate,
            @JsonProperty("取消單號") String cancellationNumber,
            @JsonProperty("訂單來源編號") String salesOrderRefId,
            @JsonProperty("訂單單號") String soNumber,
            @JsonProperty("客戶來源編號") String customerRefId,
            @JsonProperty("客戶") String customerName,
            @JsonProperty("料號來源編號") String itemRefId,
            @JsonProperty("料號名稱") String itemName,
            @JsonProperty("數量") BigDecimal quantity,
            @JsonProperty("單位") String unit,
            @JsonProperty("未稅金額") BigDecimal amount
    ) {
    }

    public record BacklogSources(
            @JsonProperty("狀態基準日") LocalDate asOf,
            @JsonProperty("未出貨明細總筆數") long totalCount,
            @JsonProperty("未出貨明細（依交期，只列前幾筆）") List<BacklogLine> lines
    ) {
    }

    public record BacklogLine(
            @JsonProperty("訂單來源編號") String salesOrderRefId,
            @JsonProperty("訂單單號") String soNumber,
            @JsonProperty("客戶來源編號") String customerRefId,
            @JsonProperty("客戶") String customerName,
            @JsonProperty("料號來源編號") String itemRefId,
            @JsonProperty("料號名稱") String itemName,
            @JsonProperty("交期") LocalDate deliveryDate,
            @JsonProperty("未出貨數量") BigDecimal remainingQuantity,
            @JsonProperty("單位") String unit,
            @JsonProperty("未稅金額") BigDecimal amount,
            @JsonProperty("供應狀態") String supplyStatus,
            @JsonProperty("已過交期") boolean overdue
    ) {
    }

    // ===== 訂單詳情 =====

    public record SalesOrderResult(
            @JsonProperty("訂單來源編號") String refId,
            @JsonProperty("訂單單號") String soNumber,
            @JsonProperty("狀態") String status,
            @JsonProperty("客戶來源編號") String customerRefId,
            @JsonProperty("客戶") String customerName,
            @JsonProperty("訂單日期") LocalDate orderDate,
            //送審後才有值
            @JsonProperty("有效未稅金額（扣除已核准取消）") BigDecimal effectiveAmount,
            @JsonProperty("明細") List<SalesOrderLine> lines
    ) {
    }

    public record SalesOrderLine(
            @JsonProperty("項次") Integer lineNo,
            @JsonProperty("料號來源編號") String itemRefId,
            @JsonProperty("料號") String itemCode,
            @JsonProperty("料號名稱") String itemName,
            @JsonProperty("單位（這一行的數量都以這個單位計）") String unit,
            @JsonProperty("訂購數量") BigDecimal orderedQuantity,
            @JsonProperty("交期") LocalDate deliveryDate,
            @JsonProperty("有效未稅金額") BigDecimal effectiveAmount,
            //核准後才有值
            @JsonProperty("供應（核准後才有）") Supply supply
    ) {
    }

    public record Supply(
            @JsonProperty("已取消") BigDecimal cancelledQuantity,
            @JsonProperty("已出貨") BigDecimal shippedQuantity,
            @JsonProperty("出貨中（已排入出貨單、還沒過帳）") BigDecimal deliveringQuantity,
            @JsonProperty("已預留") BigDecimal reservedQuantity,
            @JsonProperty("已規劃未下單") BigDecimal plannedNotOrderedQuantity,
            @JsonProperty("採購在途") BigDecimal inTransitQuantity,
            @JsonProperty("尚待規劃") BigDecimal unplannedQuantity,
            @JsonProperty("這一行還沒結的採購單") List<LinkedPurchaseOrder> purchaseOrders
    ) {
    }

    public record LinkedPurchaseOrder(
            @JsonProperty("來源編號") String refId,
            @JsonProperty("單號") String poNumber,
            @JsonProperty("狀態") String status,
            @JsonProperty("預計到貨日") LocalDate expectedArrivalDate,
            @JsonProperty("未到數量") BigDecimal openQuantity
    ) {
    }
}
