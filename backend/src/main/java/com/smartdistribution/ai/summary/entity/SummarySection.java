package com.smartdistribution.ai.summary.entity;

import lombok.Getter;

import java.util.List;

/**
 * 營運摘要可以包含的區塊，對應儀表板的四組分析
 * 看得到哪個分析，摘要就包含哪個區塊；權限和各分析服務的 @PreAuthorize 相同，改那邊時要一起改
 */
@Getter
public enum SummarySection {
    SALES("DASHBOARD_VIEW_ALL", "ANALYTICS_SALES_VIEW_ALL", "ANALYTICS_SALES_VIEW"),
    SHORTAGE("DASHBOARD_VIEW_ALL", "ANALYTICS_SHORTAGE_VIEW"),
    CUSTOMER_COOLING("DASHBOARD_VIEW_ALL", "ANALYTICS_SALES_VIEW_ALL", "ANALYTICS_SALES_VIEW"),
    RECEIVABLE("DASHBOARD_VIEW_ALL", "ANALYTICS_RECEIVABLE_VIEW");

    //有其中任一個權限就看得到這個區塊
    private final List<String> permissionCodes;

    SummarySection(String... permissionCodes) {
        this.permissionCodes = List.of(permissionCodes);
    }
}
