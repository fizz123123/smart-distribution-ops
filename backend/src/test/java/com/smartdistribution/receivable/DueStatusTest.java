package com.smartdistribution.receivable;

import com.smartdistribution.receivable.service.DueStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 應收的到期狀態：逾期是到期日早於今天；即將到期是今天到第 7 天，含頭尾
 * <p>
 * 測試設計：邊界值分析，今天固定為 2026-12-14，測昨天、今天、第 7 天、第 8 天
 */
class DueStatusTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    @ParameterizedTest(name = "到期日 {0} → {1}")
    @CsvSource(nullValues = "NULL", value = {
            "2026-01-01, OVERDUE",
            "2026-12-13, OVERDUE",
            "2026-12-14, DUE_SOON",
            "2026-12-21, DUE_SOON",
            "2026-12-22, NULL"
    })
    void dueDateFallsIntoOneRangeOrNone(LocalDate dueDate, DueStatus expected) {
        assertThat(DueStatus.of(dueDate, TODAY)).isEqualTo(expected);
    }
}
