package com.smartdistribution.purchasing;

import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.purchasing.entity.PurchaseOrderLine;
import com.smartdistribution.purchasing.entity.PurchaseOrderLineStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PO 明細的未結量：收貨、短收結案與單價未填
 * <p>
 * 訂購 10 箱、每箱 12 支，基準數量 120 支；收到剛好 120 支時明細完成
 */
class PurchaseOrderLineRulesTest {

    @Test
    void lineCompletesWhenAcceptedQuantityReachesTheOrder() {
        PurchaseOrderLine line = newLine(new BigDecimal("50"));
        assertThat(line.openBaseQty()).isEqualByComparingTo("120");

        line.receive(new BigDecimal("119"));
        assertThat(line.getStatus()).isEqualTo(PurchaseOrderLineStatus.OPEN);

        line.receive(BigDecimal.ONE);
        assertThat(line.getStatus()).isEqualTo(PurchaseOrderLineStatus.COMPLETED);
        assertThat(line.openBaseQty()).isEqualByComparingTo("0");
    }

    @Test
    void closingShortStopsWaitingForTheRest() {
        PurchaseOrderLine line = newLine(new BigDecimal("50"));
        line.receive(new BigDecimal("48"));

        line.closeShort();

        assertThat(line.getStatus()).isEqualTo(PurchaseOrderLineStatus.CLOSED_SHORT);
        assertThat(line.getCancelledBaseQty()).isEqualByComparingTo("72");
        assertThat(line.openBaseQty()).isEqualByComparingTo("0");
    }

    @Test
    void completedLineIsNotChangedByClosingShort() {
        PurchaseOrderLine line = newLine(new BigDecimal("50"));
        line.receive(new BigDecimal("120"));

        line.closeShort();

        assertThat(line.getStatus()).isEqualTo(PurchaseOrderLineStatus.COMPLETED);
        assertThat(line.getCancelledBaseQty()).isEqualByComparingTo("0");
    }

    @Test
    void lineWithoutUnitPriceHasNoAmountYet() {
        assertThat(newLine(null).getLineAmountExcludingTax()).isNull();
        assertThat(newLine(new BigDecimal("50")).getLineAmountExcludingTax()).isEqualByComparingTo("500");
    }

    private static PurchaseOrderLine newLine(BigDecimal unitPrice) {
        return new PurchaseOrderLine(
                null, 1, 1L, null, new BigDecimal("10"), UnitOfMeasure.BOX, new BigDecimal("12"), unitPrice);
    }
}
