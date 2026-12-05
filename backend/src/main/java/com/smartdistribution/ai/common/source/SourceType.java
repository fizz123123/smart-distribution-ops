package com.smartdistribution.ai.common.source;

/**
 * AI 可以引用的來源類型；前端依類型與 ID 組成站內連結
 * AI 引用來源用的是代碼或單號（見 SourceCatalog），類型只在後端與前端使用，模型看不到
 */
public enum SourceType {
    CUSTOMER,
    ITEM,
    SUPPLIER,
    SALES_ORDER,
    PURCHASE_ORDER,
    RECEIVABLE
}
