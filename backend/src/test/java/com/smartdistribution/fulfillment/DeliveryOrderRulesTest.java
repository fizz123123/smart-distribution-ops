package com.smartdistribution.fulfillment;

import com.smartdistribution.fulfillment.entity.DeliveryOrder;
import com.smartdistribution.fulfillment.entity.DeliveryOrderLine;
import com.smartdistribution.masterdata.common.UnitOfMeasure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 出貨單的備註正規化，以及「這次有沒有出」的判斷
 */
class DeliveryOrderRulesTest {

    private static final LocalDate PLANNED = LocalDate.of(2026, 12, 15);

    @ParameterizedTest(name = "備註 [{0}] → {1}")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, NULL",
            "'', NULL",
            "'  ', NULL",
            "' 下午 3 點前送達 ', 下午 3 點前送達"
    })
    void blankRemarkIsStoredAsNull(String remark, String expected) {
        DeliveryOrder deliveryOrder = new DeliveryOrder(1L, PLANNED, remark, 1L);

        assertThat(deliveryOrder.getRemark()).isEqualTo(expected);
        assertThat(deliveryOrder.isDraft()).isTrue();
    }

    @Test
    void lineIsShippedOnlyWhenActualQuantityIsPositive() {
        DeliveryOrderLine line = new DeliveryOrderLine(
                null, 1, 1L, 1L, UnitOfMeasure.STICK, BigDecimal.ONE, new BigDecimal("10"));

        //倉管還沒回報實際數量
        assertThat(line.isShipped()).isFalse();

        line.recordActual(BigDecimal.ZERO);
        assertThat(line.isShipped()).isFalse();

        line.recordActual(new BigDecimal("1"));
        assertThat(line.isShipped()).isTrue();
    }
}
