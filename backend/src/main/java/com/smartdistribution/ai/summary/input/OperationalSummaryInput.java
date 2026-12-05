package com.smartdistribution.ai.summary.input;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartdistribution.ai.common.input.AnalyticsInput;

import java.time.LocalDate;
import java.util.List;

/**
 * 營運摘要送給 AI 的輸入，轉成 JSON 放在使用者訊息裡，也原樣存進摘要紀錄
 * 四個分析區塊的格式和營運助理共用（AnalyticsInput）；這裡只多了期間與篩選條件
 * 沒有包含的區塊為 null
 * 不放來源清單：清單有資料庫 ID 與類型，模型看不到才不會寫進文字；每個對象已經帶著自己的代碼或單號，
 * 完整的來源清單另外存在摘要紀錄（OperationalSummary#getSourceReferencesJson）
 */
public record OperationalSummaryInput(
        @JsonProperty("期間") Period period,
        @JsonProperty("包含的區塊") List<String> includedSections,
        @JsonProperty("篩選條件") Filters filters,
        @JsonProperty("接單與營收") AnalyticsInput.Sales sales,
        @JsonProperty("缺貨與採購") AnalyticsInput.Shortage shortage,
        @JsonProperty("交易降溫") AnalyticsInput.CustomerCooling customerCooling,
        @JsonProperty("應收與逾期") AnalyticsInput.Receivable receivable
) {

    public record Period(
            @JsonProperty("本期起日") LocalDate from,
            @JsonProperty("本期迄日") LocalDate to,
            @JsonProperty("前期起日") LocalDate previousFrom,
            @JsonProperty("前期迄日") LocalDate previousTo,
            //迄日不晚於今天；迄日在未來時為 false，本期的數字還會增加
            @JsonProperty("本期已結束") boolean periodComplete,
            @JsonProperty("狀態基準日") LocalDate asOf
    ) {
    }

    public record Filters(
            @JsonProperty("只看這個客戶") Target customer,
            @JsonProperty("只看這個料號") Target item,
            //不送業務姓名
            @JsonProperty("只看某位業務負責的訂單") boolean responsibleSalesFiltered
    ) {

        //代碼是 AI 引用來源用的代號；附上名稱，模型才不會用代碼稱呼
        public record Target(
                @JsonProperty("代碼") String code,
                @JsonProperty("名稱") String name
        ) {
        }
    }
}
