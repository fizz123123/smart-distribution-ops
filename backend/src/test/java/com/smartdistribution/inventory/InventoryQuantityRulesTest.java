package com.smartdistribution.inventory;

import com.smartdistribution.inventory.entity.InventoryBalance;
import com.smartdistribution.inventory.entity.InventoryReservation;
import com.smartdistribution.inventory.entity.InventoryReservationEvent;
import com.smartdistribution.inventory.entity.ReservationEventType;
import com.smartdistribution.inventory.entity.ReservationSourceType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 庫存與預留的數量保護：服務層會先擋下並回友善訊息，entity 是最後一道保護
 * <p>
 * 測試設計：邊界值分析。實體數量 10、已預留 4 的餘額，各規則都測「剛好到邊界」可以、「超過邊界 1」不行
 */
class InventoryQuantityRulesTest {

    private InventoryBalance balance;

    @BeforeEach
    void prepareBalance() {
        //實體 10、已預留 4、可用 6
        balance = new InventoryBalance(1L);
        balance.change(qty("10"));
        balance.increaseReserved(qty("4"));
    }

    @Test
    void onHandCanDropToReservedButNotBelow() {
        assertThat(balance.availableQty()).isEqualByComparingTo("6");

        balance.change(qty("-6"));
        assertThat(balance.getOnHandQty()).isEqualByComparingTo("4");

        assertThatThrownBy(() -> balance.change(qty("-1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("已預留");
    }

    @Test
    void onHandCanNeverBeNegative() {
        InventoryBalance empty = new InventoryBalance(2L);

        empty.change(BigDecimal.ZERO);
        assertThatThrownBy(() -> empty.change(qty("-1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("小於 0");
    }

    @Test
    void reservedCanReachOnHandButNotExceedIt() {
        balance.increaseReserved(qty("6"));
        assertThat(balance.availableQty()).isEqualByComparingTo("0");

        assertThatThrownBy(() -> balance.increaseReserved(qty("1")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reservedCanBeReleasedToZeroButNotBelow() {
        balance.decreaseReserved(qty("4"));
        assertThat(balance.getReservedQty()).isEqualByComparingTo("0");

        assertThatThrownBy(() -> balance.decreaseReserved(qty("1")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reservationCanBeConsumedToZeroButNotBelow() {
        InventoryReservation reservation = new InventoryReservation(1L, 1L, "SO-000001", 1L);
        reservation.increase(qty("3"));

        reservation.decrease(qty("3"));
        assertThat(reservation.getOpenQty()).isEqualByComparingTo("0");

        assertThatThrownBy(() -> reservation.decrease(qty("0.01")))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest(name = "預留事件數量 {0} 不合法")
    @ValueSource(strings = {"0", "-1", "-0.01"})
    void reservationEventNeedsPositiveQuantity(String quantity) {
        assertThatThrownBy(() -> event(qty(quantity))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void smallestPositiveQuantityIsAccepted() {
        assertThat(event(qty("0.01")).getQuantity()).isEqualByComparingTo("0.01");
    }

    private static InventoryReservationEvent event(BigDecimal quantity) {
        return new InventoryReservationEvent(
                null, ReservationEventType.RESERVE, quantity, ReservationSourceType.SO_APPROVAL, 1L, 1L,
                Instant.parse("2026-12-14T00:00:00Z"));
    }

    private static BigDecimal qty(String value) {
        return new BigDecimal(value);
    }
}
