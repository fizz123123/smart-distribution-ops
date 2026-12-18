package com.smartdistribution.fulfillment;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 同一張出貨單同時送出兩次過帳：只能成功一次，庫存只扣一次、應收只建立一張
 * 測試本身不加 @Transactional：兩個執行緒必須各自提交交易，才會真的在 DO 表頭上互相等待
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeliveryOrderConcurrentPostTest extends DeliveryOrderTestSupport {

    @Test
    void postingTheSameDeliveryOrderTwiceShipsOnlyOnce() throws Exception {
        String warehouseManager = login(createUser("race-do-wh-manager", "WAREHOUSE_MANAGER"));
        String salesManager = login(createUser("race-do-sales-manager", "SALES_MANAGER"));
        String firstWarehouse = login(createUser("race-do-warehouse-1", "WAREHOUSE"));
        String secondWarehouse = login(createUser("race-do-warehouse-2", "WAREHOUSE"));
        ApprovedOrder order = createApprovedOrder(warehouseManager, salesManager, "5", "5");

        Long deliveryOrderId = createDeliveryOrder(
                order.salesToken(),
                order.salesOrderId(),
                doLine(order.salesOrderLineId(), "5")
        );
        ready(firstWarehouse, deliveryOrderId, actualLine(findDeliveryOrderLineIds(deliveryOrderId).getFirst(), "5"))
                .andExpect(status().isOk());

        //兩人拿同一個版本號同時按下過帳
        Long version = deliveryOrderVersion(firstWarehouse, deliveryOrderId);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Integer> statuses;

        try {
            Future<Integer> first = executor.submit(postAfter(start, firstWarehouse, deliveryOrderId, version));
            Future<Integer> second = executor.submit(postAfter(start, secondWarehouse, deliveryOrderId, version));
            start.countDown();
            statuses = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }

        //後到的一方等前一方提交後，因版本或狀態不符被擋下
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(onHandQty(order.item())).isEqualByComparingTo("0");
        assertThat(reservedQty(order.item())).isEqualByComparingTo("0");
        assertThat(countOf(
                """
                SELECT COUNT(*) FROM inventory_transaction
                WHERE transaction_type = 'DELIVERY' AND company_item_id = ?
                """,
                order.item().getId()
        )).isEqualTo(1);
        assertThat(countOf("SELECT COUNT(*) FROM receivable WHERE delivery_order_id = ?", deliveryOrderId))
                .isEqualTo(1);
        assertConsistent(warehouseManager, order.item());
    }

    private Callable<Integer> postAfter(CountDownLatch start, String token, Long deliveryOrderId, Long version) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            return mockMvc.perform(post("/api/v1/delivery-orders/{id}/post", deliveryOrderId)
                            .header("Authorization", bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"actualShipmentDate": "%s", "version": %d}
                                    """.formatted(today(), version)))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };
    }

    private Integer countOf(String sql, Long id) {
        return jdbcTemplate.queryForObject(sql, Integer.class, id);
    }
}
