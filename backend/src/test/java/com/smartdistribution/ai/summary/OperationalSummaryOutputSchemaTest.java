package com.smartdistribution.ai.summary;

import com.smartdistribution.ai.summary.output.OperationalSummaryOutput;
import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 送給 OpenAI 的 JSON Schema 要符合它的嚴格模式限制
 * 整合測試用的假模型不會檢查 schema，不在這裡擋的話，要到真的呼叫 OpenAI 才會收到 400
 */
class OperationalSummaryOutputSchemaTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void refHasNoSiblingKeywordsAndEnumDescriptionsStayInDefinitions() {
        //和 ChatClient 產生 schema 的方式相同
        String schema = new BeanOutputConverter<>(OperationalSummaryOutput.class).getJsonSchema();
        Map<String, Object> root = jsonMapper.readValue(schema, new TypeReference<>() {
        });

        //OpenAI：$ref cannot have keywords {'description'}，例如欄位上的說明遇到被抽成定義的 enum
        List<String> violations = new ArrayList<>();
        collectRefWithSiblings(root, "$", violations);
        assertThat(violations).isEmpty();

        //enum 的說明改寫在 enum 上，仍然要出現在 schema 裡，模型才讀得到
        List<String> descriptions = new ArrayList<>();
        collectDescriptions(root, descriptions);
        assertThat(descriptions)
                .anyMatch(description -> description.contains("本週內要處理"))
                .anyMatch(description -> description.contains("MANAGEMENT"));
    }

    private static void collectRefWithSiblings(Object node, String path, List<String> violations) {
        if (node instanceof Map<?, ?> map) {
            if (map.containsKey("$ref") && map.size() > 1) {
                violations.add(path + " " + map.keySet());
            }
            map.forEach((key, value) -> collectRefWithSiblings(value, path + "." + key, violations));
        } else if (node instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                collectRefWithSiblings(list.get(index), path + "[" + index + "]", violations);
            }
        }
    }

    private static void collectDescriptions(Object node, List<String> descriptions) {
        if (node instanceof Map<?, ?> map) {
            if (map.get("description") instanceof String description) {
                descriptions.add(description);
            }
            map.values().forEach(value -> collectDescriptions(value, descriptions));
        } else if (node instanceof List<?> list) {
            list.forEach(value -> collectDescriptions(value, descriptions));
        }
    }
}
