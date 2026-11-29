package com.smartdistribution.ai.common.output;

import com.fasterxml.jackson.annotation.JsonClassDescription;

/**
 * 建議行動交給哪個部門處理；主管看摘要時要決定的不只是先做什麼，還有交給誰
 * 說明放在 enum 上的原因同 Severity
 */
@JsonClassDescription("建議由哪個部門處理；需要營運主管取捨或決定優先順序時填 MANAGEMENT")
public enum OwnerRole {
    SALES,      //業務：和客戶聯繫、確認訂單與交期
    PURCHASING, //採購：下單、催貨、和供應商確認交期
    WAREHOUSE,  //倉管：庫存與出貨安排
    FINANCE,    //財務：催收、確認帳款
    MANAGEMENT  //營運主管：需要取捨或決定優先順序，例如是否暫停對某個客戶出貨
}
