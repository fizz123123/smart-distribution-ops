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

    /**
     * 來源編號 → 資料的 ID；營運助理的工具收到模型帶的編號時用
     *
     * @param refId 例如 CUSTOMER:12
     * @return 例如 12
     * @throws IllegalArgumentException 不是這個類型的編號；訊息會交回模型，讓它換參數
     */
    public Long idOf(String refId) {
        String expectedPrefix = prefix + ":";
        String value = refId == null ? "" : refId.strip();

        if (value.startsWith(expectedPrefix)) {
            try {
                return Long.valueOf(value.substring(expectedPrefix.length()));
            } catch (NumberFormatException exception) {
                //格式不對，和前綴不對一樣處理
            }
        }
        throw new IllegalArgumentException("「" + refId + "」不是這類資料的來源編號，要像 " + expectedPrefix + "12");
    }
}
