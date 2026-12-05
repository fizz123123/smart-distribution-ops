package com.smartdistribution.demo.seed;

import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.sales.service.SalesAnalyticsService;
import com.smartdistribution.demo.plan.DemoPlan;
import com.smartdistribution.inventory.dto.response.InventoryConsistencyResponse;
import com.smartdistribution.inventory.service.InventoryQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 建好後和計畫的預期數字對照：營收、接單、取消與未出貨用儀表板同一個服務算，和畫面看到的一致
 * <p>
 * 只對照不隨日期變的數字；交易降溫、逾期天數這類依今天計算的數字不在這裡檢查
 */
@Slf4j
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class DemoSelfCheck {

    //營運主管看得到全部分析；倉管主管看得到庫存一致性檢查
    private static final String MANAGER = "chou";
    private static final String WAREHOUSE_MANAGER = "huang";

    private static final Map<String, String> COUNT_TABLES = Map.of(
            "salesOrders", "sales_order",
            "purchaseOrders", "purchase_order",
            "goodsReceipts", "goods_receipt",
            "deliveryOrders", "delivery_order",
            "receivables", "receivable",
            "payments", "payment",
            "cancellations", "sales_order_cancellation"
    );

    private final DemoActors actors;
    private final SalesAnalyticsService salesAnalyticsService;
    private final InventoryQueryService inventoryQueryService;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 對照預期數字並印出結果，有不一致時丟出例外
     *
     * @param expected 計畫的預期數字
     */
    public void check(DemoPlan.Expected expected) {
        Map<String, Object[]> results = new LinkedHashMap<>();

        expected.counts().forEach((name, count) -> results.put(
                "單據數 " + name,
                new Object[]{count, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM " + COUNT_TABLES.get(name), Long.class
                )}
        ));

        //期間選整個 11 月，前期就是整個 10 月
        SalesAnalysisResponse sales = actors.as(MANAGER, () -> salesAnalyticsService.findSalesAnalysis(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), null, null, null
        ));
        SalesAnalysisResponse.Comparison comparison = sales.comparison();
        results.put("營收 2026-10", pair(expected.revenue().get("2026-10"), comparison.revenue().previous()));
        results.put("營收 2026-11", pair(expected.revenue().get("2026-11"), comparison.revenue().current()));
        results.put("新增接單 2026-10",
                pair(expected.newOrders().get("2026-10"), comparison.newOrderAmount().previous()));
        results.put("新增接單 2026-11",
                pair(expected.newOrders().get("2026-11"), comparison.newOrderAmount().current()));
        results.put("取消額 2026-10",
                pair(expected.cancellations().get("2026-10"), comparison.cancellationAmount().previous()));
        results.put("取消額 2026-11",
                pair(expected.cancellations().get("2026-11"), comparison.cancellationAmount().current()));
        results.put("已接單未出貨", pair(expected.backlog(), sales.backlog().amount()));

        Map<String, BigDecimal> available = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT item.item_code, balance.on_hand_qty - balance.reserved_qty AS available
                FROM inventory_balance balance
                JOIN company_item item ON item.id = balance.company_item_id
                """, row -> {
            available.put(row.getString("item_code"), row.getBigDecimal("available"));
        });
        expected.available().forEach((item, qty) ->
                results.put("可用庫存 " + item, pair(qty, available.get(item)))
        );

        int mismatches = 0;
        for (Map.Entry<String, Object[]> result : results.entrySet()) {
            boolean same = same(result.getValue()[0], result.getValue()[1]);
            if (!same) {
                mismatches++;
            }
            log.info("{} {}：預期 {}，實際 {}", same ? "✔" : "✘", result.getKey(),
                    result.getValue()[0], result.getValue()[1]);
        }

        InventoryConsistencyResponse consistency =
                actors.as(WAREHOUSE_MANAGER, inventoryQueryService::checkConsistency);
        if (!consistency.issues().isEmpty()) {
            mismatches++;
            log.info("✘ 庫存一致性：{}", consistency.issues());
        } else {
            log.info("✔ 庫存一致性：{} 個料號", consistency.checkedItemCount());
        }

        if (mismatches > 0) {
            throw new IllegalStateException("自我檢查有 " + mismatches + " 項和計畫不一致");
        }
    }

    private static Object[] pair(Object expected, Object actual) {
        return new Object[]{expected, actual};
    }

    private static boolean same(Object expected, Object actual) {
        if (expected instanceof BigDecimal a && actual instanceof BigDecimal b) {
            return a.compareTo(b) == 0;
        }
        return Objects.equals(expected, actual);
    }
}
