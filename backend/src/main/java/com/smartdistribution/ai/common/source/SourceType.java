package com.smartdistribution.ai.common.source;

/**
 * AI 可以引用的來源類型；編號格式是「前綴:ID」，例如 CUSTOMER:12、SO:345
 * 前綴一看就知道指的是什麼，前端也依類型組成站內連結
 */
public enum SourceType {
    CUSTOMER("CUSTOMER"),
    ITEM("ITEM"),
    SUPPLIER("SUPPLIER"),
    SALES_ORDER("SO"),
    PURCHASE_ORDER("PO"),
    RECEIVABLE("RECEIVABLE");

    private final String prefix;

    SourceType(String prefix) {
        this.prefix = prefix;
    }

    /**
     * 組出來源編號
     *
     * @param id 資料的 ID
     * @return 例如 CUSTOMER:12
     */
    public String refIdOf(Long id) {
        return prefix + ":" + id;
    }
}
