package com.smartdistribution.ai.common.source;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AI 用代碼或單號引用來源，不另外編來源編號（D-104）
 */
class SourceCatalogTest {

    @Test
    void codeOrDocumentNumberIsTheRefId() {
        SourceCatalog catalog = new SourceCatalog();

        assertThat(catalog.register(SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行"))
                .isEqualTo("CUS-000012");
        assertThat(catalog.register(SourceType.RECEIVABLE, 106L, "AR-000106", null)).isEqualTo("AR-000106");

        assertThat(catalog.references()).containsExactly(
                new SourceReference("CUS-000012", SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行"),
                new SourceReference("AR-000106", SourceType.RECEIVABLE, 106L, "AR-000106", null)
        );
    }

    @Test
    void sameRecordIsListedOnce() {
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行");
        catalog.register(SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行");

        assertThat(catalog.references()).hasSize(1);
    }

    @Test
    void sameCodeForDifferentRecordsFails() {
        //公司料號由使用者輸入，可能取成和單號相同的寫法
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.ITEM, 3L, "SO-000001", "取名像單號的料號");

        assertThatThrownBy(() -> catalog.register(SourceType.SALES_ORDER, 1L, "SO-000001", null))
                .isInstanceOf(SourceCodeConflictException.class)
                .hasMessageContaining("SO-000001");
    }

    @Test
    void recordWithoutCodeCannotBeASource() {
        assertThatThrownBy(() -> new SourceCatalog().register(SourceType.CUSTOMER, 12L, null, "冠宇"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SourceCatalog().register(SourceType.CUSTOMER, 12L, " ", "冠宇"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sameCodeForAnotherRecordOfTheSameTypeFails() {
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行");

        assertThatThrownBy(() -> catalog.register(SourceType.CUSTOMER, 13L, "CUS-000012", "另一個客戶"))
                .isInstanceOf(SourceCodeConflictException.class);
    }

    @Test
    void findLooksUpByCodeAndType() {
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行");

        assertThat(catalog.find("CUS-000012", SourceType.CUSTOMER)).map(SourceReference::id).contains(12L);
        assertThat(catalog.find("CUS-000012", SourceType.ITEM)).isEmpty();
        assertThat(catalog.find("CUS-000099", SourceType.CUSTOMER)).isEmpty();
    }

    @Test
    void savedListsAreReadBackWithoutChecks() {
        //改版前存的紀錄是 CUSTOMER:12 這種格式，照樣讀得進來
        SourceCatalog catalog = SourceCatalog.of(List.of(
                new SourceReference("CUSTOMER:12", SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行"),
                new SourceReference("CUS-000012", SourceType.CUSTOMER, 12L, "CUS-000012", "冠宇冷凍空調工程行")
        ));

        assertThat(catalog.unknownRefIds(List.of("CUSTOMER:12", "CUS-000012", "CUS-000099")))
                .containsExactly("CUS-000099");
        assertThat(SourceCatalog.of(null).references()).isEmpty();
    }

    @Test
    void savedJsonIsReadBack() {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        SourceCatalog catalog = new SourceCatalog();
        catalog.register(SourceType.RECEIVABLE, 106L, "AR-000106", null);

        String json = jsonMapper.writeValueAsString(catalog.references());

        assertThat(SourceCatalog.fromJson(json, jsonMapper).references()).isEqualTo(catalog.references());
        //改版前的摘要紀錄沒有存來源清單
        assertThat(SourceCatalog.fromJson(null, jsonMapper).references()).isEmpty();
    }
}
