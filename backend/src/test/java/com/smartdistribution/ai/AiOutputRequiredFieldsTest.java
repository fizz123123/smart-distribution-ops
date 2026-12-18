package com.smartdistribution.ai;

import com.smartdistribution.ai.assistant.output.AssistantAnswer;
import com.smartdistribution.ai.common.output.Finding;
import com.smartdistribution.ai.common.output.OwnerRole;
import com.smartdistribution.ai.common.output.RecommendedAction;
import com.smartdistribution.ai.common.output.Severity;
import com.smartdistribution.ai.summary.output.OperationalSummaryOutput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * AI 輸出的最低檢查：OpenAI 保證格式，但欄位仍可能是 null 或空白，會讓後面的程式出錯或顯示空白
 * <p>
 * 測試設計：完整的輸出是唯一的有效等價類；每次只把一個欄位換成無效值（null、空白、清單裡有 null 項目、
 * 項目的來源是 null），確認每一種都會被擋下
 */
class AiOutputRequiredFieldsTest {

    private static final Finding FINDING =
            new Finding("應收逾期增加", "逾期 31～60 天增加", Severity.HIGH, "逾期金額 12 萬", List.of("AR-000106"));
    private static final RecommendedAction ACTION = new RecommendedAction(
            "催收", "本週聯繫客戶", Severity.HIGH, "逾期金額 12 萬", List.of("AR-000106"), OwnerRole.FINANCE);

    @Test
    void completeSummaryPasses() {
        assertThat(summary(fields()).hasRequiredFields()).isTrue();
        //沒有任何項目也算完整：資料不足時 AI 可以給空清單
        assertThat(new OperationalSummaryOutput("整體平穩。", List.of(), List.of(), List.of(), List.of(), List.of())
                .hasRequiredFields()).isTrue();
    }

    static Stream<Arguments> incompleteSummaries() {
        Finding findingWithoutSources = new Finding("標題", "說明", Severity.LOW, "依據", null);
        RecommendedAction actionWithoutSources =
                new RecommendedAction("標題", "說明", Severity.LOW, "依據", null, OwnerRole.SALES);

        return Stream.of(
                arguments("總結是 null", with(0, null)),
                arguments("總結只有空白", with(0, "  ")),
                arguments("重要變化是 null", with(1, null)),
                arguments("風險是 null", with(2, null)),
                arguments("可能原因是 null", with(3, null)),
                arguments("建議行動是 null", with(4, null)),
                arguments("資料限制是 null", with(5, null)),
                arguments("重要變化裡有 null 項目", with(1, Arrays.asList(FINDING, null))),
                arguments("風險的來源是 null", with(2, List.of(findingWithoutSources))),
                arguments("建議行動裡有 null 項目", with(4, Arrays.asList(ACTION, null))),
                arguments("建議行動的來源是 null", with(4, List.of(actionWithoutSources)))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("incompleteSummaries")
    void incompleteSummaryIsRejected(String caseName, Object[] fields) {
        assertThat(summary(fields).hasRequiredFields()).isFalse();
    }

    @Test
    void summaryCitesEachSourceOnceInOrder() {
        OperationalSummaryOutput output = new OperationalSummaryOutput(
                "總結。",
                List.of(FINDING),
                List.of(new Finding("缺貨", "說明", Severity.MEDIUM, "依據", List.of("PUS-34", "AR-000106"))),
                List.of(),
                List.of(ACTION),
                List.of()
        );

        assertThat(output.citedRefIds()).containsExactly("AR-000106", "PUS-34");
    }

    static Stream<Arguments> answers() {
        return Stream.of(
                arguments("完整", new AssistantAnswer("本月營收 120 萬。", List.of(), List.of()), true),
                arguments("回答是 null", new AssistantAnswer(null, List.of(), List.of()), false),
                arguments("回答只有空白", new AssistantAnswer(" ", List.of(), List.of()), false),
                arguments("來源是 null", new AssistantAnswer("回答", null, List.of()), false),
                arguments("建議追問是 null", new AssistantAnswer("回答", List.of(), null), false)
        );
    }

    @ParameterizedTest(name = "營運助理的回答：{0}")
    @MethodSource("answers")
    void assistantAnswerNeedsTextAndBothLists(String caseName, AssistantAnswer answer, boolean expected) {
        assertThat(answer.hasRequiredFields()).isEqualTo(expected);
    }

    private static Object[] fields() {
        return new Object[]{"總結。", List.of(FINDING), List.of(FINDING), List.of(FINDING), List.of(ACTION),
                List.of("資料只到本月 14 日")};
    }

    //完整輸出只換掉一個欄位
    private static Object[] with(int index, Object value) {
        List<Object> fields = new ArrayList<>(Arrays.asList(fields()));
        fields.set(index, value);
        return fields.toArray();
    }

    @SuppressWarnings("unchecked")
    private static OperationalSummaryOutput summary(Object[] fields) {
        return new OperationalSummaryOutput(
                (String) fields[0],
                (List<Finding>) fields[1],
                (List<Finding>) fields[2],
                (List<Finding>) fields[3],
                (List<RecommendedAction>) fields[4],
                (List<String>) fields[5]
        );
    }
}
