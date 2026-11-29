package com.smartdistribution.ai.summary.mapper;

import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.analytics.common.service.AnalyticsNote;
import com.smartdistribution.analytics.common.service.PurchaseStatusRules;
import com.smartdistribution.analytics.common.service.SupplyStatus;
import com.smartdistribution.analytics.cooling.service.CoolingLevel;
import com.smartdistribution.analytics.receivable.service.AgingBucket;
import com.smartdistribution.analytics.shortage.service.ShortageRisk;

/**
 * 把分析結果裡的代碼換成給 AI 看的中文
 *
 * <p>為什麼在程式裡翻，而不是在提示詞叫模型翻：輸入裡有 BELOW_SAFETY_STOCK 這類代碼時，
 * 模型很容易照抄到給人看的文字裡，提示詞怎麼禁止都擋不乾淨（v1～v3 的驗收報告）；輸入只有中文，就沒有代碼可以抄
 *
 * <p>switch 沒有 default：分析模組新增代碼而這裡忘了翻，會直接編譯失敗
 */
final class InputLabels {

    private InputLabels() {
    }

    static String of(SummarySection section) {
        return switch (section) {
            case SALES -> "接單與營收";
            case SHORTAGE -> "缺貨與採購";
            case CUSTOMER_COOLING -> "交易降溫";
            case RECEIVABLE -> "應收與逾期";
        };
    }

    static String of(AnalyticsNote note) {
        if (note == null) {
            return null;
        }
        return switch (note) {
            case NO_PRIOR_BASELINE -> "前期是 0，沒有變化率";
            case INSUFFICIENT_DATA -> "資料不足，沒有算出數字";
            case NO_RECENT_USAGE -> "近 30 天沒有出貨，沒有可支撐天數";
            case INSUFFICIENT_HISTORY -> "沒有完成的採購紀錄，沒有平均採購週期";
        };
    }

    static String of(ShortageRisk risk) {
        return switch (risk) {
            case BELOW_SAFETY_STOCK -> "可用量低於安全庫存";
            case BELOW_REORDER_POINT -> "可用量加採購在途低於再訂購點，現在不下單，下一批到之前就會斷貨";
            case UNPLANNED_DEMAND -> "已核准的訂單還有尚待規劃的數量";
            case PO_NOT_APPROVED -> "缺的料只排進還沒核准的採購單";
            case ARRIVAL_AFTER_DELIVERY -> "已核准的採購單預計晚於訂單交期到貨";
            case ARRIVAL_OVERDUE -> "已核准的採購單過了預計到貨日還沒收齊";
        };
    }

    static String of(SupplyStatus status) {
        return switch (status) {
            case UNPLANNED -> "缺料待處理";
            case PURCHASE_DELAY_RISK -> "採購延遲風險";
            case PLANNED_NOT_ORDERED -> "已規劃未下單";
            case PARTIALLY_RECEIVED -> "部分到貨";
            case IN_TRANSIT -> "採購在途";
            case READY -> "已備齊";
        };
    }

    static String of(CoolingLevel level) {
        return switch (level) {
            case HIGH -> "高：距上次交易超過平均交易週期 2 倍";
            case MEDIUM -> "中：距上次交易超過平均交易週期 1.5 倍";
        };
    }

    static String of(AgingBucket bucket) {
        return switch (bucket) {
            case NOT_DUE -> "未到期";
            case DAYS_1_30 -> "逾期 1～30 天";
            case DAYS_31_60 -> "逾期 31～60 天";
            case DAYS_61_90 -> "逾期 61～90 天";
            case OVER_90 -> "逾期超過 90 天";
        };
    }

    //PO 狀態是字串，分類和採購在途、已規劃未下單的算法相同
    static String purchaseOrderStatus(String status) {
        return PurchaseStatusRules.isApproved(status) ? "已核准" : "尚未核准";
    }
}
