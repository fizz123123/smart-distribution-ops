package com.smartdistribution.pricing;

import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.pricing.entity.CustomerPrice;
import com.smartdistribution.pricing.entity.PriceStatus;
import com.smartdistribution.pricing.entity.StandardPrice;
import com.smartdistribution.pricing.service.PriceLookupService.ApplicablePrice;
import com.smartdistribution.pricing.service.PricePeriods;
import com.smartdistribution.pricing.service.PriceSource;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * 價格版本的狀態與期間規則；客戶價格與標準售價共用同一套規則
 * <p>
 * 測試設計：
 * <ul>
 *   <li>狀態轉換：每個操作在五種狀態各執行一次，允許的狀態檢查轉換結果，其餘回 PRICE_STATUS_CONFLICT</li>
 *   <li>邊界值：被新版本截短時，原截止日分成「不限期、晚於新版前一天、等於前一天、早於前一天」</li>
 * </ul>
 */
class PriceVersionLifecycleTest {

    private static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    private static final LocalDate NEXT_FROM = LocalDate.of(2026, 7, 1);
    private static final LocalDate LAST_DAY = NEXT_FROM.minusDays(1);
    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    private enum Operation {
        APPROVE, REJECT, END_BEFORE, REVOKE
    }

    private static final Map<Operation, Set<PriceStatus>> ALLOWED_FROM = Map.of(
            Operation.APPROVE, EnumSet.of(PriceStatus.PENDING_REVIEW),
            Operation.REJECT, EnumSet.of(PriceStatus.PENDING_REVIEW),
            Operation.END_BEFORE, EnumSet.of(PriceStatus.ACTIVE, PriceStatus.REPLACED),
            Operation.REVOKE, EnumSet.of(PriceStatus.ACTIVE, PriceStatus.REPLACED)
    );

    private static final Map<Operation, PriceStatus> RESULT = Map.of(
            Operation.APPROVE, PriceStatus.ACTIVE,
            Operation.REJECT, PriceStatus.REJECTED,
            Operation.END_BEFORE, PriceStatus.REPLACED,
            Operation.REVOKE, PriceStatus.REVOKED
    );

    /**
     * 兩種價格包成相同的操作介面
     */
    private interface PriceVersion {
        PriceStatus status();

        LocalDate effectiveTo();

        void approve();

        void reject();

        void endBefore(LocalDate nextEffectiveFrom);

        void revoke();
    }

    private record Kind(String name, Function<LocalDate, PriceVersion> factory) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("客戶價格", effectiveTo -> customerPrice(new CustomerPrice(
                    null, UnitOfMeasure.STICK, new BigDecimal("120"), FROM, effectiveTo, 1L))),
            new Kind("標準售價", effectiveTo -> standardPrice(new StandardPrice(
                    null, UnitOfMeasure.STICK, new BigDecimal("150"), FROM, effectiveTo, 1L)))
    );

    static Stream<Arguments> everyKindOperationAndStatus() {
        return KINDS.stream().flatMap(kind -> Arrays.stream(Operation.values()).flatMap(operation ->
                Arrays.stream(PriceStatus.values()).map(status -> arguments(kind, operation, status))));
    }

    @ParameterizedTest(name = "{0} 在 {2} 狀態執行 {1}")
    @MethodSource("everyKindOperationAndStatus")
    void operationFollowsTheTransitionTable(Kind kind, Operation operation, PriceStatus from) {
        PriceVersion price = kind.factory().apply(null);
        moveTo(price, from);

        if (ALLOWED_FROM.get(operation).contains(from)) {
            run(price, operation);
            assertThat(price.status()).isEqualTo(RESULT.get(operation));
        } else {
            assertThatThrownBy(() -> run(price, operation))
                    .isInstanceOf(BusinessException.class)
                    .extracting(exception -> ((BusinessException) exception).getErrorCode())
                    .isEqualTo(ErrorCode.PRICE_STATUS_CONFLICT);
            assertThat(price.status()).isEqualTo(from);
        }
    }

    static Stream<Arguments> everyKindAndEffectiveTo() {
        return KINDS.stream().flatMap(kind -> Stream.of(
                arguments(kind, "不限期", null, LAST_DAY),
                arguments(kind, "晚於新版前一天", LAST_DAY.plusDays(1), LAST_DAY),
                arguments(kind, "等於新版前一天", LAST_DAY, LAST_DAY),
                arguments(kind, "早於新版前一天", LAST_DAY.minusDays(1), LAST_DAY.minusDays(1))
        ));
    }

    @ParameterizedTest(name = "{0} 原截止日{1}，新版 2026-07-01 生效 → 截止日 {3}")
    @MethodSource("everyKindAndEffectiveTo")
    void nextVersionCutsTheEndDateOnlyWhenItWouldOverlap(
            Kind kind,
            String caseName,
            LocalDate effectiveTo,
            LocalDate expectedEffectiveTo
    ) {
        PriceVersion price = kind.factory().apply(effectiveTo);
        price.approve();

        price.endBefore(NEXT_FROM);

        assertThat(price.effectiveTo()).isEqualTo(expectedEffectiveTo);
        assertThat(price.status()).isEqualTo(PriceStatus.REPLACED);
    }

    @ParameterizedTest(name = "截止日 {0}，判斷日 2026-06-30 → 仍有效 {1}")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, true",
            "2026-06-29, false",
            "2026-06-30, true",
            "2026-07-01, true"
    })
    void versionIsStillEffectiveUntilItsEndDate(LocalDate effectiveTo, boolean expected) {
        assertThat(PricePeriods.stillEffectiveOn(effectiveTo, LAST_DAY)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "和 {0}：同一筆價格 {1}")
    @MethodSource("otherPrices")
    void samePriceNeedsSameSourceAndId(String caseName, boolean expected, ApplicablePrice other) {
        ApplicablePrice price = new ApplicablePrice(PriceSource.CUSTOMER_PRICE, 7L, new BigDecimal("120"), FROM, null);

        assertThat(price.isSamePrice(other)).isEqualTo(expected);
    }

    static Stream<Arguments> otherPrices() {
        BigDecimal samePrice = new BigDecimal("120");
        return Stream.of(
                arguments("沒有價格", false, null),
                arguments("另一個來源、同 ID 同價", false,
                        new ApplicablePrice(PriceSource.STANDARD_PRICE, 7L, samePrice, FROM, null)),
                arguments("同來源、另一個版本、同價", false,
                        new ApplicablePrice(PriceSource.CUSTOMER_PRICE, 8L, samePrice, FROM, null)),
                arguments("同來源、同 ID", true,
                        new ApplicablePrice(PriceSource.CUSTOMER_PRICE, 7L, samePrice, FROM, null))
        );
    }

    //從待覆核走正常流程到指定狀態
    private static void moveTo(PriceVersion price, PriceStatus target) {
        switch (target) {
            case PENDING_REVIEW -> {
            }
            case ACTIVE -> price.approve();
            case REJECTED -> price.reject();
            case REPLACED -> {
                price.approve();
                price.endBefore(NEXT_FROM);
            }
            case REVOKED -> {
                price.approve();
                price.revoke();
            }
        }
        assertThat(price.status()).isEqualTo(target);
    }

    private static void run(PriceVersion price, Operation operation) {
        switch (operation) {
            case APPROVE -> price.approve();
            case REJECT -> price.reject();
            case END_BEFORE -> price.endBefore(NEXT_FROM);
            case REVOKE -> price.revoke();
        }
    }

    private static PriceVersion customerPrice(CustomerPrice price) {
        return adapter(price::getStatus, price::getEffectiveTo,
                () -> price.approve(2L, NOW, FROM),
                () -> price.reject(2L, NOW),
                price::endBefore,
                () -> price.revoke(2L, " 單價輸入錯誤 ", NOW));
    }

    private static PriceVersion standardPrice(StandardPrice price) {
        return adapter(price::getStatus, price::getEffectiveTo,
                () -> price.approve(2L, NOW, FROM),
                () -> price.reject(2L, NOW),
                price::endBefore,
                () -> price.revoke(2L, " 單價輸入錯誤 ", NOW));
    }

    private static PriceVersion adapter(
            Supplier<PriceStatus> status,
            Supplier<LocalDate> effectiveTo,
            Runnable approve,
            Runnable reject,
            Consumer<LocalDate> endBefore,
            Runnable revoke
    ) {
        return new PriceVersion() {
            @Override
            public PriceStatus status() {
                return status.get();
            }

            @Override
            public LocalDate effectiveTo() {
                return effectiveTo.get();
            }

            @Override
            public void approve() {
                approve.run();
            }

            @Override
            public void reject() {
                reject.run();
            }

            @Override
            public void endBefore(LocalDate nextEffectiveFrom) {
                endBefore.accept(nextEffectiveFrom);
            }

            @Override
            public void revoke() {
                revoke.run();
            }
        };
    }
}
