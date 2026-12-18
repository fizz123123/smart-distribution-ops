package com.smartdistribution.receivable;

import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * 兩筆收款同時核銷同一張應收：已核銷總額不得超過應收金額；同一筆收款同時重送也只建立一筆
 * 測試本身不加 @Transactional：兩個執行緒必須各自提交交易，才會真的在應收列上互相等待
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentConcurrentAllocationTest extends ReceivableTestSupport {

    @Test
    void twoPaymentsNeverAllocateMoreThanTheBalance() throws Exception {
        OpenReceivable receivable = openReceivable();
        String firstFinance = login(createUser("race-pay-finance-1", "FINANCE"));
        String secondFinance = login(createUser("race-pay-finance-2", "FINANCE"));

        //應收 2,100：兩人同時各核銷 1,500，加起來會超收
        List<Integer> statuses = runTogether(
                () -> payStatus(firstFinance, UUID.randomUUID().toString(), receivable, "1500"),
                () -> payStatus(secondFinance, UUID.randomUUID().toString(), receivable, "1500")
        );

        //後到的一方等前一方提交後，重新算出餘額只剩 600，核銷金額超過餘額被拒絕
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(countPayments(receivable.customerId())).isEqualTo(1);
        getReceivable(receivable.financeToken(), receivable.id())
                .andExpect(jsonPath("$.status").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.paidAmount").value(1500))
                .andExpect(jsonPath("$.balance").value(600));
    }

    @Test
    void resendingTheSamePaymentConcurrentlyCreatesItOnce() throws Exception {
        OpenReceivable receivable = openReceivable();
        String clientRequestId = UUID.randomUUID().toString();

        //網路逾時後前端重送：同一個 clientRequestId 幾乎同時送到兩次
        List<Integer> statuses = runTogether(
                () -> payStatus(receivable.financeToken(), clientRequestId, receivable, "1000"),
                () -> payStatus(receivable.financeToken(), clientRequestId, receivable, "1000")
        );

        //後到的一方等前一方提交後查到同一筆收款，回 200 與原本那筆，不重複核銷
        assertThat(statuses).containsExactlyInAnyOrder(201, 200);
        assertThat(countPayments(receivable.customerId())).isEqualTo(1);
        getReceivable(receivable.financeToken(), receivable.id())
                .andExpect(jsonPath("$.paidAmount").value(1000))
                .andExpect(jsonPath("$.balance").value(1100));
    }

    //出貨過帳後確認成正式應收，含稅 2,100
    private OpenReceivable openReceivable() throws Exception {
        String warehouseManager = login(createUser("race-pay-wh-manager", "WAREHOUSE_MANAGER"));
        String salesManager = login(createUser("race-pay-sales-manager", "SALES_MANAGER"));
        String warehouse = login(createUser("race-pay-warehouse", "WAREHOUSE"));
        String finance = login(createUser("race-pay-finance", "FINANCE"));

        MainOrder order = createMainOrder(warehouseManager, salesManager, PaymentTerm.NET_30);
        Long receivableId = findReceivableId(shipAndPost(order, warehouse, "10", "5", today()));
        confirmReceivable(finance, receivableId);

        return new OpenReceivable(receivableId, order.customer().getId(), finance);
    }

    private int payStatus(String token, String clientRequestId, OpenReceivable receivable, String amount)
            throws Exception {
        return pay(
                token,
                clientRequestId,
                receivable.customerId(),
                amount,
                today(),
                allocation(receivable.id(), amount)
        ).andReturn().getResponse().getStatus();
    }

    //兩個動作都準備好之後才同時開始，回傳兩邊的 HTTP 狀態碼
    private static List<Integer> runTogether(Callable<Integer> first, Callable<Integer> second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Integer> firstResult = executor.submit(after(start, first));
            Future<Integer> secondResult = executor.submit(after(start, second));
            start.countDown();

            return List.of(firstResult.get(30, TimeUnit.SECONDS), secondResult.get(30, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private static Callable<Integer> after(CountDownLatch start, Callable<Integer> action) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            return action.call();
        };
    }

    private record OpenReceivable(Long id, Long customerId, String financeToken) {
    }
}
