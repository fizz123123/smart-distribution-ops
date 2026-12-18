package com.smartdistribution.ai;

import com.smartdistribution.ai.assistant.entity.AssistantConversation;
import com.smartdistribution.ai.assistant.entity.AssistantTurn;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.entity.SummarySection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AI 紀錄的長度限制與「結束後不能再更新」
 * <p>
 * 測試設計：邊界值分析。對話標題取前 50 字、錯誤訊息最多 500 字，各測上限減 1、上限、上限加 1
 */
class AiRecordLimitsTest {

    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    @ParameterizedTest(name = "第一個問題 {0} 字 → 標題 {1} 字")
    @CsvSource({"49, 49", "50, 50", "51, 50"})
    void conversationTitleKeepsAtMost50Characters(int questionLength, int titleLength) {
        AssistantConversation conversation = new AssistantConversation(1L, "問".repeat(questionLength), NOW);

        assertThat(conversation.getTitle()).hasSize(titleLength);
    }

    @ParameterizedTest(name = "錯誤訊息 {0} 字 → 存 {1} 字")
    @CsvSource({"499, 499", "500, 500", "501, 500"})
    void errorMessagesKeepAtMost500Characters(int messageLength, int storedLength) {
        String message = "錯".repeat(messageLength);

        AssistantTurn turn = new AssistantTurn(1L, "問題", "v1", NOW);
        turn.fail(AiFailureReason.AI_CALL_FAILED, message, NOW);
        OperationalSummary summary = newSummary();
        summary.fail(AiFailureReason.AI_CALL_FAILED, message, NOW);

        assertThat(turn.getErrorMessage()).hasSize(storedLength);
        assertThat(summary.getErrorMessage()).hasSize(storedLength);
    }

    @Test
    void finishedTurnCannotBeUpdated() {
        AssistantTurn turn = new AssistantTurn(1L, "問題", "v1", NOW);
        turn.complete("[]", NOW);

        assertThat(turn.isCompleted()).isTrue();
        assertThatThrownBy(() -> turn.fail(AiFailureReason.AI_CALL_FAILED, "失敗", NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void finishedSummaryCannotBeUpdated() {
        OperationalSummary summary = newSummary();
        assertThat(summary.isGenerating()).isTrue();

        summary.complete(NOW);

        assertThat(summary.isGenerating()).isFalse();
        assertThatThrownBy(() -> summary.recordAiResponse("{}", "gpt-5-mini", 1, 1))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> summary.fail(AiFailureReason.AI_CALL_FAILED, "失敗", NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    private static OperationalSummary newSummary() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        return new OperationalSummary(
                today.withDayOfMonth(1), today, today.minusMonths(1).withDayOfMonth(1), today.minusMonths(1),
                null, null, null, List.of(SummarySection.SALES), "{}", "[]", "v1", 1L, NOW);
    }
}
