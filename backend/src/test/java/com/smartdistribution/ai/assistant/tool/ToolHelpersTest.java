package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceCodeConflictException;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 營運助理工具的共用處理：模型帶來的參數怎麼解讀，以及工具出錯時交回模型的訊息
 */
class ToolHelpersTest {

    @ParameterizedTest(name = "日期 [{0}] 視為沒帶")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void blankDateMeansDefaultPeriod(String date) {
        assertThat(ToolParams.dateOf(date)).isNull();
    }

    @Test
    void dateIsParsedAfterStrippingSpaces() {
        assertThat(ToolParams.dateOf(" 2026-11-01 ")).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThatThrownBy(() -> ToolParams.dateOf("2026/11/01"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2026-11-01");
    }

    @Test
    void argumentsSkipParametersThatWereNotGiven() {
        assertThat(ToolParams.arguments("from", "2026-11-01", "to", null, "customer", " ", "item", "PUS-34"))
                .containsExactly(
                        Map.entry("from", "2026-11-01"),
                        Map.entry("item", "PUS-34")
                );
    }

    @ParameterizedTest(name = "代碼 [{0}] 視為不篩選")
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void blankCodeMeansNoFilter(String code) {
        //沒帶代碼時不會查詢，所以不需要真的服務
        SourceCodeResolver resolver = new SourceCodeResolver(null, null);

        assertThat(resolver.customerIdOf(code, new SourceCatalog())).isNull();
        assertThat(resolver.itemIdOf(code, new SourceCatalog())).isNull();
    }

    @Test
    void codesAlreadyInTheCatalogAreResolvedWithoutSearching() {
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇");
        catalog.register(SourceType.ITEM, 34L, "PUS-34", "PU 管墊");
        SourceCodeResolver resolver = new SourceCodeResolver(null, null);

        assertThat(resolver.customerIdOf(" CUS-000012 ", catalog)).isEqualTo(12L);
        assertThat(resolver.itemIdOf("PUS-34", catalog)).isEqualTo(34L);
    }

    @Test
    void toolErrorsBecomeMessagesForTheModel() {
        ToolErrorProcessor processor = new ToolErrorProcessor();

        assertThat(processor.process(failure(new AccessDeniedException("denied"))))
                .isEqualTo(ToolErrorProcessor.ACCESS_DENIED);
        assertThat(processor.process(failure(new IllegalArgumentException("日期格式不對"))))
                .isEqualTo("日期格式不對");
        assertThat(processor.process(failure(new BusinessException(ErrorCode.VERSION_CONFLICT, "業務規則訊息"))))
                .isEqualTo("業務規則訊息");
        //未預期的錯誤不把內部訊息交給模型
        assertThat(processor.process(failure(new IllegalStateException("SQL 錯誤細節"))))
                .isEqualTo(ToolErrorProcessor.UNEXPECTED);
    }

    @Test
    void sourceCodeConflictFailsTheWholeTurn() {
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.ITEM, 3L, "SO-000001", "取名像單號的料號");
        SourceCodeConflictException conflict = catchConflict(
                () -> catalog.register(SourceType.SALES_ORDER, 1L, "SO-000001", null));

        assertThatThrownBy(() -> new ToolErrorProcessor().process(failure(conflict))).isSameAs(conflict);
    }

    private static ToolExecutionException failure(Throwable cause) {
        ToolDefinition definition = ToolDefinition.builder()
                .name("salesAnalysis")
                .description("測試用工具")
                .inputSchema("{}")
                .build();
        return new ToolExecutionException(definition, cause);
    }

    private static SourceCodeConflictException catchConflict(Runnable action) {
        try {
            action.run();
        } catch (SourceCodeConflictException exception) {
            return exception;
        }
        throw new AssertionError("應該要發生代號重複");
    }
}
