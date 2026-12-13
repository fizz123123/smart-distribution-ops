package com.smartdistribution.shared.openapi;

import java.util.List;

/**
 * Swagger 頁面上的 API 分組名稱。
 * <p>
 * 每個 controller 用 {@code @Tag(name = ApiTags.XXX)} 標示所屬分組；
 * {@link #DISPLAY_ORDER} 決定分組在頁面上的排列順序，依業務流程排列。
 */
public final class ApiTags {

    public static final String AUTH = "登入與密碼";
    public static final String USER = "帳號管理";
    public static final String APPROVAL = "核准";
    public static final String CUSTOMER = "客戶";
    public static final String SUPPLIER = "供應商";
    public static final String UNIT = "計量單位";
    public static final String COMPANY_ITEM = "公司料號";
    public static final String INVENTORY_POLICY = "庫存政策";
    public static final String CUSTOMER_ITEM_MAPPING = "客戶料號對照";
    public static final String STANDARD_PRICE = "標準價";
    public static final String CUSTOMER_PRICE = "客戶價";
    public static final String APPLICABLE_PRICE = "適用價格查詢";
    public static final String SALES_ORDER = "銷售訂單 SO";
    public static final String SALES_ORDER_CANCELLATION = "SO 餘量取消";
    public static final String PURCHASE_ORDER = "採購單 PO";
    public static final String GOODS_RECEIPT = "收貨入庫";
    public static final String INVENTORY = "庫存";
    public static final String INVENTORY_ADJUSTMENT = "庫存調整";
    public static final String DELIVERY_ORDER = "出貨單 DO";
    public static final String RECEIVABLE = "應收";
    public static final String PAYMENT = "收款與核銷";
    public static final String ANALYTICS_OVERVIEW = "儀表板－總覽";
    public static final String ANALYTICS_SALES = "儀表板－銷售";
    public static final String ANALYTICS_RECEIVABLE = "儀表板－應收";
    public static final String ANALYTICS_SHORTAGE = "儀表板－缺貨";
    public static final String ANALYTICS_COOLING = "儀表板－客戶冷卻";
    public static final String AI_SUMMARY = "AI 營運摘要";
    public static final String AI_ASSISTANT = "AI 營運助理";

    public static final List<String> DISPLAY_ORDER = List.of(
            AUTH, USER, APPROVAL,
            CUSTOMER, SUPPLIER, UNIT, COMPANY_ITEM, INVENTORY_POLICY, CUSTOMER_ITEM_MAPPING,
            STANDARD_PRICE, CUSTOMER_PRICE, APPLICABLE_PRICE,
            SALES_ORDER, SALES_ORDER_CANCELLATION,
            PURCHASE_ORDER, GOODS_RECEIPT, INVENTORY, INVENTORY_ADJUSTMENT,
            DELIVERY_ORDER, RECEIVABLE, PAYMENT,
            ANALYTICS_OVERVIEW, ANALYTICS_SALES, ANALYTICS_RECEIVABLE, ANALYTICS_SHORTAGE, ANALYTICS_COOLING,
            AI_SUMMARY, AI_ASSISTANT
    );

    private ApiTags() {
    }
}
