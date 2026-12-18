package com.smartdistribution.receivable;

import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.receivable.entity.Payment;
import com.smartdistribution.receivable.entity.PaymentMethod;
import com.smartdistribution.receivable.entity.Receivable;
import com.smartdistribution.receivable.entity.ReceivableStatus;
import com.smartdistribution.receivable.service.DueStatus;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 應收的確認與收款狀態
 * <p>
 * 測試設計：已收金額用邊界值分析，總額 1,050 元，測 0、0.01、1,049.99、1,050
 */
class ReceivableRulesTest {

    private static final LocalDate SHIPPED = LocalDate.of(2026, 12, 1);
    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    @Test
    void unconfirmedReceivableCannotTakePaymentsOrInvoiceCorrections() {
        Receivable receivable = newReceivable();

        assertThat(receivable.isConfirmed()).isFalse();
        assertThat(receivable.hasBalance()).isFalse();
        assertStatusConflict(() -> receivable.updatePaymentStatus(BigDecimal.ZERO));
        assertStatusConflict(() -> receivable.correctExternalInvoice("AB12345678", SHIPPED));
    }

    @Test
    void receivableIsConfirmedOnlyOnce() {
        Receivable receivable = newReceivable();
        receivable.confirm("AB12345678", SHIPPED, 1L, NOW);

        assertThat(receivable.getStatus()).isEqualTo(ReceivableStatus.OPEN);
        assertStatusConflict(() -> receivable.confirm("AB00000000", SHIPPED, 1L, NOW));

        receivable.correctExternalInvoice("AB87654321", SHIPPED.plusDays(1));
        assertThat(receivable.getExternalInvoiceNumber()).isEqualTo("AB87654321");
    }

    @ParameterizedTest(name = "已收 {0} 元 → {1}，還能收款 {2}")
    @CsvSource({
            "0, OPEN, true",
            "0.01, PARTIALLY_PAID, true",
            "1049.99, PARTIALLY_PAID, true",
            "1050, PAID, false"
    })
    void paidAmountDecidesTheStatus(BigDecimal paidAmount, ReceivableStatus expected, boolean hasBalance) {
        Receivable receivable = newReceivable();
        receivable.confirm("AB12345678", SHIPPED, 1L, NOW);

        receivable.updatePaymentStatus(paidAmount);

        assertThat(receivable.getStatus()).isEqualTo(expected);
        assertThat(receivable.hasBalance()).isEqualTo(hasBalance);
    }

    @Test
    void paidReceivableHasNoDueStatus() {
        Receivable receivable = newReceivable();
        receivable.confirm("AB12345678", SHIPPED, 1L, NOW);
        //出貨當天付款，到期日 12/1，以 12/14 來看已逾期
        assertThat(receivable.dueStatus(LocalDate.of(2026, 12, 14))).isEqualTo(DueStatus.OVERDUE);

        receivable.updatePaymentStatus(new BigDecimal("1050"));

        assertThat(receivable.dueStatus(LocalDate.of(2026, 12, 14))).isNull();
    }

    @ParameterizedTest(name = "參考號碼 [{0}] → {1}")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, NULL",
            "'', NULL",
            "'  ', NULL",
            "' 0012345 ', 0012345"
    })
    void blankReferenceNumberIsStoredAsNull(String referenceNumber, String expected) {
        Payment payment = new Payment(
                "client-1", 1L, SHIPPED, new BigDecimal("500"), PaymentMethod.BANK_TRANSFER, referenceNumber, 1L);

        assertThat(payment.getReferenceNumber()).isEqualTo(expected);
    }

    private static Receivable newReceivable() {
        return new Receivable(1L, "DO-000001", 1L, "SO-000001", 1L, PaymentTerm.DUE_0, SHIPPED,
                new BigDecimal("1000"), new BigDecimal("50"), new BigDecimal("1050"));
    }

    private static void assertStatusConflict(Runnable operation) {
        assertThatThrownBy(operation::run)
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(ErrorCode.RECEIVABLE_STATUS_CONFLICT);
    }
}
