package com.smartdistribution.purchasing;

import com.smartdistribution.purchasing.entity.PurchaseOrder;
import com.smartdistribution.purchasing.entity.PurchaseOrderStatus;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * PO 的狀態轉換：每個操作在七種狀態各執行一次
 * <p>
 * 已部分收貨的 PO 不能取消，要改用短收結案，所以會回 PO_HAS_RECEIPTS 而不是一般的狀態衝突
 */
class PurchaseOrderLifecycleTest {

    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");
    private static final LocalDate ARRIVAL = LocalDate.of(2026, 12, 20);

    private enum Operation {
        UPDATE_DRAFT, SUBMIT, APPROVE, RETURN_FOR_REVISION, CANCEL_DRAFT,
        RECEIVE_PART, RECEIVE_ALL, CANCEL_APPROVED, CLOSE_SHORT
    }

    private static final Set<PurchaseOrderStatus> EDITABLE =
            EnumSet.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.RETURNED);
    private static final Set<PurchaseOrderStatus> RECEIVABLE =
            EnumSet.of(PurchaseOrderStatus.APPROVED, PurchaseOrderStatus.PARTIALLY_RECEIVED);

    private static final Map<Operation, Set<PurchaseOrderStatus>> ALLOWED_FROM = Map.of(
            Operation.UPDATE_DRAFT, EDITABLE,
            Operation.SUBMIT, EDITABLE,
            Operation.APPROVE, EnumSet.of(PurchaseOrderStatus.PENDING_APPROVAL),
            Operation.RETURN_FOR_REVISION, EnumSet.of(PurchaseOrderStatus.PENDING_APPROVAL),
            Operation.CANCEL_DRAFT, EDITABLE,
            Operation.RECEIVE_PART, RECEIVABLE,
            Operation.RECEIVE_ALL, RECEIVABLE,
            Operation.CANCEL_APPROVED, EnumSet.of(PurchaseOrderStatus.APPROVED),
            Operation.CLOSE_SHORT, EnumSet.of(PurchaseOrderStatus.PARTIALLY_RECEIVED)
    );

    //null 代表狀態不變
    private static final Map<Operation, PurchaseOrderStatus> RESULT = Map.of(
            Operation.SUBMIT, PurchaseOrderStatus.PENDING_APPROVAL,
            Operation.APPROVE, PurchaseOrderStatus.APPROVED,
            Operation.RETURN_FOR_REVISION, PurchaseOrderStatus.RETURNED,
            Operation.CANCEL_DRAFT, PurchaseOrderStatus.CANCELLED,
            Operation.RECEIVE_PART, PurchaseOrderStatus.PARTIALLY_RECEIVED,
            Operation.RECEIVE_ALL, PurchaseOrderStatus.CLOSED,
            Operation.CANCEL_APPROVED, PurchaseOrderStatus.CANCELLED,
            Operation.CLOSE_SHORT, PurchaseOrderStatus.CLOSED
    );

    static Stream<Arguments> everyOperationAndStatus() {
        return Arrays.stream(Operation.values()).flatMap(operation ->
                Arrays.stream(PurchaseOrderStatus.values()).map(status -> arguments(operation, status)));
    }

    @ParameterizedTest(name = "在 {1} 狀態執行 {0}")
    @MethodSource("everyOperationAndStatus")
    void operationFollowsTheTransitionTable(Operation operation, PurchaseOrderStatus from) {
        PurchaseOrder purchaseOrder = new PurchaseOrder(1L, 1L, ARRIVAL, null);
        moveTo(purchaseOrder, from);

        if (ALLOWED_FROM.get(operation).contains(from)) {
            run(purchaseOrder, operation);
            assertThat(purchaseOrder.getStatus()).isEqualTo(RESULT.getOrDefault(operation, from));
            return;
        }

        ErrorCode expected = operation == Operation.CANCEL_APPROVED && from == PurchaseOrderStatus.PARTIALLY_RECEIVED
                ? ErrorCode.PO_HAS_RECEIPTS
                : ErrorCode.PO_STATUS_CONFLICT;
        assertThatThrownBy(() -> run(purchaseOrder, operation))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(expected);
        assertThat(purchaseOrder.getStatus()).isEqualTo(from);
    }

    @ParameterizedTest(name = "備註 [{0}] → {1}")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, NULL",
            "'', NULL",
            "'   ', NULL",
            "' 請附出廠證明 ', 請附出廠證明"
    })
    void blankRemarkIsStoredAsNull(String remark, String expected) {
        PurchaseOrder purchaseOrder = new PurchaseOrder(1L, 1L, ARRIVAL, remark);

        assertThat(purchaseOrder.getRemark()).isEqualTo(expected);
    }

    private static void moveTo(PurchaseOrder purchaseOrder, PurchaseOrderStatus target) {
        switch (target) {
            case DRAFT -> {
            }
            case PENDING_APPROVAL -> submit(purchaseOrder);
            case RETURNED -> {
                submit(purchaseOrder);
                purchaseOrder.returnForRevision();
            }
            case APPROVED -> {
                submit(purchaseOrder);
                purchaseOrder.approve(NOW);
            }
            case PARTIALLY_RECEIVED -> {
                submit(purchaseOrder);
                purchaseOrder.approve(NOW);
                purchaseOrder.recordReceipt(false);
            }
            case CLOSED -> {
                submit(purchaseOrder);
                purchaseOrder.approve(NOW);
                purchaseOrder.recordReceipt(true);
            }
            case CANCELLED -> purchaseOrder.cancelDraft();
        }
        assertThat(purchaseOrder.getStatus()).isEqualTo(target);
    }

    private static void submit(PurchaseOrder purchaseOrder) {
        purchaseOrder.submit(new BigDecimal("1000"), NOW);
    }

    private static void run(PurchaseOrder purchaseOrder, Operation operation) {
        switch (operation) {
            case UPDATE_DRAFT -> purchaseOrder.updateDraft(2L, ARRIVAL.plusDays(3), "改由另一家供應商", NOW);
            case SUBMIT -> submit(purchaseOrder);
            case APPROVE -> purchaseOrder.approve(NOW);
            case RETURN_FOR_REVISION -> purchaseOrder.returnForRevision();
            case CANCEL_DRAFT -> purchaseOrder.cancelDraft();
            case RECEIVE_PART -> purchaseOrder.recordReceipt(false);
            case RECEIVE_ALL -> purchaseOrder.recordReceipt(true);
            case CANCEL_APPROVED -> purchaseOrder.cancelApproved(2L, " 供應商停產 ", NOW);
            case CLOSE_SHORT -> purchaseOrder.closeShort(2L, " 剩餘數量不再交貨 ", NOW);
        }
    }
}
