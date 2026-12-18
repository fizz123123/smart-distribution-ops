package com.smartdistribution.sales;

import com.smartdistribution.sales.entity.SalesOrderCancellation;
import com.smartdistribution.sales.entity.SalesOrderCancellationStatus;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * 餘量取消申請的狀態轉換：每個操作在五種狀態各執行一次
 * <p>
 * 撤回只能從草稿或退回進入；待核准的申請要先被退回才能撤回
 */
class SalesOrderCancellationLifecycleTest {

    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    private enum Operation {
        UPDATE_DRAFT, SUBMIT, APPROVE, RETURN_FOR_REVISION, WITHDRAW
    }

    private static final Set<SalesOrderCancellationStatus> EDITABLE =
            EnumSet.of(SalesOrderCancellationStatus.DRAFT, SalesOrderCancellationStatus.RETURNED);

    private static final Map<Operation, Set<SalesOrderCancellationStatus>> ALLOWED_FROM = Map.of(
            Operation.UPDATE_DRAFT, EDITABLE,
            Operation.SUBMIT, EDITABLE,
            Operation.APPROVE, EnumSet.of(SalesOrderCancellationStatus.PENDING_APPROVAL),
            Operation.RETURN_FOR_REVISION, EnumSet.of(SalesOrderCancellationStatus.PENDING_APPROVAL),
            Operation.WITHDRAW, EDITABLE
    );

    //null 代表狀態不變
    private static final Map<Operation, SalesOrderCancellationStatus> RESULT = Map.of(
            Operation.SUBMIT, SalesOrderCancellationStatus.PENDING_APPROVAL,
            Operation.APPROVE, SalesOrderCancellationStatus.APPROVED,
            Operation.RETURN_FOR_REVISION, SalesOrderCancellationStatus.RETURNED,
            Operation.WITHDRAW, SalesOrderCancellationStatus.WITHDRAWN
    );

    static Stream<Arguments> everyOperationAndStatus() {
        return Arrays.stream(Operation.values()).flatMap(operation ->
                Arrays.stream(SalesOrderCancellationStatus.values()).map(status -> arguments(operation, status)));
    }

    @ParameterizedTest(name = "在 {1} 狀態執行 {0}")
    @MethodSource("everyOperationAndStatus")
    void operationFollowsTheTransitionTable(Operation operation, SalesOrderCancellationStatus from) {
        SalesOrderCancellation cancellation = new SalesOrderCancellation(null, " 客戶改用其他規格 ", 1L);
        assertThat(cancellation.getReason()).isEqualTo("客戶改用其他規格");
        moveTo(cancellation, from);

        if (ALLOWED_FROM.get(operation).contains(from)) {
            run(cancellation, operation);
            assertThat(cancellation.getStatus()).isEqualTo(RESULT.getOrDefault(operation, from));
        } else {
            assertThatThrownBy(() -> run(cancellation, operation))
                    .isInstanceOf(BusinessException.class)
                    .extracting(exception -> ((BusinessException) exception).getErrorCode())
                    .isEqualTo(ErrorCode.SO_CANCELLATION_STATUS_CONFLICT);
            assertThat(cancellation.getStatus()).isEqualTo(from);
        }
    }

    private static void moveTo(SalesOrderCancellation cancellation, SalesOrderCancellationStatus target) {
        switch (target) {
            case DRAFT -> {
            }
            case PENDING_APPROVAL -> cancellation.submit();
            case RETURNED -> {
                cancellation.submit();
                cancellation.returnForRevision();
            }
            case APPROVED -> {
                cancellation.submit();
                cancellation.approve(NOW);
            }
            case WITHDRAWN -> cancellation.withdraw();
        }
        assertThat(cancellation.getStatus()).isEqualTo(target);
    }

    private static void run(SalesOrderCancellation cancellation, Operation operation) {
        switch (operation) {
            case UPDATE_DRAFT -> cancellation.updateDraft("改成部分取消", NOW);
            case SUBMIT -> cancellation.submit();
            case APPROVE -> cancellation.approve(NOW);
            case RETURN_FOR_REVISION -> cancellation.returnForRevision();
            case WITHDRAW -> cancellation.withdraw();
        }
    }
}
