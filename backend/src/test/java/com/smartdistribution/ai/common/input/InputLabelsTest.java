package com.smartdistribution.ai.common.input;

import com.smartdistribution.analytics.common.service.AnalyticsNote;
import com.smartdistribution.analytics.common.service.SupplyStatus;
import com.smartdistribution.analytics.cooling.service.CoolingLevel;
import com.smartdistribution.analytics.receivable.service.AgingBucket;
import com.smartdistribution.analytics.shortage.service.ShortageRisk;
import com.smartdistribution.sales.entity.SalesOrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 送給 AI 的代碼都要換成中文：每一個列舉值都要有說明，新增列舉值時漏寫會在這裡發現
 */
class InputLabelsTest {

    @ParameterizedTest
    @EnumSource(AnalyticsNote.class)
    void everyNoteHasALabel(AnalyticsNote note) {
        assertThat(InputLabels.of(note)).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(ShortageRisk.class)
    void everyShortageRiskHasALabel(ShortageRisk risk) {
        assertThat(InputLabels.of(risk)).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(SupplyStatus.class)
    void everySupplyStatusHasALabel(SupplyStatus status) {
        assertThat(InputLabels.of(status)).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(CoolingLevel.class)
    void everyCoolingLevelHasALabel(CoolingLevel level) {
        assertThat(InputLabels.of(level)).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(AgingBucket.class)
    void everyAgingBucketHasALabel(AgingBucket bucket) {
        assertThat(InputLabels.of(bucket)).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(SalesOrderStatus.class)
    void everySalesOrderStatusHasALabel(SalesOrderStatus status) {
        assertThat(InputLabels.of(status)).isNotBlank();
    }

    @Test
    void labelsAreDistinctWithinEachType() {
        assertThat(Arrays.stream(SalesOrderStatus.values()).map(InputLabels::of)).doesNotHaveDuplicates();
        assertThat(Arrays.stream(SupplyStatus.values()).map(InputLabels::of)).doesNotHaveDuplicates();
    }

    @Test
    void missingNoteAndUnitStayNull() {
        assertThat(InputLabels.of((AnalyticsNote) null)).isNull();
        assertThat(InputLabels.unitOf(null)).isNull();
        assertThat(InputLabels.unitOf("PCS")).isEqualTo("個");
    }
}
