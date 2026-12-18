package com.smartdistribution.demo.plan;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class DemoPlanDatesTest {

    private static final String PLAN = """
            {"meta": {"dataEnd": "2026-12-04", "demoWindow": ["2026-12-07", "2026-12-14"], "seed": 23},
             "events": [{"date": "2026-12-31", "at": "15:20", "number": "SO-000123", "qty": 5}],
             "expected": {"revenue": {"2026-11": 1000}}}
            """;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void shiftsEveryDateByWholeWeeks() {
        JsonNode plan = jsonMapper.readTree(PLAN);

        DemoPlanDates.shift(plan, 2);

        assertThat(plan.at("/meta/dataEnd").stringValue()).isEqualTo("2026-12-18");
        assertThat(plan.at("/meta/demoWindow/0").stringValue()).isEqualTo("2026-12-21");
        assertThat(plan.at("/meta/demoWindow/1").stringValue()).isEqualTo("2026-12-28");
        //跨年也照日曆平移
        assertThat(plan.at("/events/0/date").stringValue()).isEqualTo("2027-01-14");
    }

    @Test
    void leavesTimesNumbersAndMonthKeysAlone() {
        JsonNode plan = jsonMapper.readTree(PLAN);

        DemoPlanDates.shift(plan, 2);

        assertThat(plan.at("/events/0/at").stringValue()).isEqualTo("15:20");
        assertThat(plan.at("/events/0/number").stringValue()).isEqualTo("SO-000123");
        assertThat(plan.at("/events/0/qty").intValue()).isEqualTo(5);
        assertThat(plan.at("/meta/seed").intValue()).isEqualTo(23);
        assertThat(plan.at("/expected/revenue/2026-11").intValue()).isEqualTo(1000);
    }

    @Test
    void zeroWeeksChangesNothing() {
        JsonNode plan = jsonMapper.readTree(PLAN);

        DemoPlanDates.shift(plan, 0);

        assertThat(plan).isEqualTo(jsonMapper.readTree(PLAN));
    }
}
