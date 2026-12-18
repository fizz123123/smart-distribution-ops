package com.smartdistribution.inventory;

import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.masterdata.companyitem.entity.CompanyItem;
import com.smartdistribution.masterdata.customer.entity.Customer;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.masterdata.customeritemmapping.entity.CustomerItemMapping;
import com.smartdistribution.sales.SalesOrderTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 庫存調減與訂單核准同時搶同一料號：不論誰先拿到鎖，實體庫存都不會低於已預留
 * 測試本身不加 @Transactional：兩個執行緒必須各自提交交易，才會真的在餘額列上互相等待
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InventoryAdjustmentConcurrentApprovalTest extends SalesOrderTestSupport {

    @Test
    void stockDecreaseRacingAnApprovalNeverBreachesReservations() throws Exception {
        String sales = login(createUser("race-adj-sales", "SALES"));
        String salesManager = login(createUser("race-adj-sales-manager", "SALES_MANAGER"));
        String warehouseManager = login(createUser("race-adj-wh-manager", "WAREHOUSE_MANAGER"));

        Customer customer = createActiveCustomer(PaymentTerm.DUE_0);
        CompanyItem item = createActiveItem(UnitOfMeasure.PCS);
        CustomerItemMapping mapping = createActiveMapping(customer, item);
        createActivePrice(mapping, UnitOfMeasure.PCS, "200");
        postOpeningBalance(warehouseManager, item, "5");

        //訂單要 5 個，同時有人把 5 個全部報損
        Long salesOrderId = createSubmittedOrder(sales, draftBody(customer, line(mapping, "5", UnitOfMeasure.PCS)));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        int approval;
        int adjustment;

        try {
            Future<Integer> approving = executor.submit(after(start, () ->
                    approve(salesManager, salesOrderId).andReturn().getResponse().getStatus()));
            Future<Integer> adjusting = executor.submit(after(start, () ->
                    writeOff(warehouseManager, item, "5")));
            start.countDown();
            approval = approving.get(30, TimeUnit.SECONDS);
            adjustment = adjusting.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        //核准一定成功；調減先到就全部報損，訂單只預留到 0，核准先到則調減會侵蝕預留而被拒絕
        assertThat(approval).isEqualTo(200);
        assertThat(adjustment).isIn(201, 409);
        if (adjustment == 201) {
            assertThat(onHandQty(item)).isEqualByComparingTo("0");
            assertThat(reservedQty(item)).isEqualByComparingTo("0");
        } else {
            assertThat(onHandQty(item)).isEqualByComparingTo("5");
            assertThat(reservedQty(item)).isEqualByComparingTo("5");
        }
        assertThat(onHandQty(item)).isGreaterThanOrEqualTo(reservedQty(item));
        assertConsistent(warehouseManager, item);
    }

    private int writeOff(String token, CompanyItem item, String quantity) throws Exception {
        return mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "reasonType": "DAMAGE",
                                  "description": "整合測試報損",
                                  "lines": [{"companyItemId": %d, "quantityChangeBase": -%s}]
                                }
                                """.formatted(item.getId(), quantity)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private static <T> Callable<T> after(CountDownLatch start, Callable<T> action) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            return action.call();
        };
    }
}
