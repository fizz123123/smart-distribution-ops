package com.smartdistribution.demo.plan;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 把計畫裡的日期整體往後平移，同一份計畫就能配合不同的展示週
 * <p>
 * 只平移 yyyy-MM-dd 格式的字串值；月份 key（yyyy-MM）、時間（HH:mm）與單號都不動。
 * 平移整數週，星期幾不變，假日、出貨週期與故事單之間的相對關係也不變。
 */
public final class DemoPlanDates {

    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final int DAYS_PER_WEEK = 7;

    private DemoPlanDates() {
    }

    /**
     * 把計畫 JSON 裡所有日期往後平移，直接修改傳入的 node
     *
     * @param plan  計畫的 JSON
     * @param weeks 平移的週數，0 代表不變
     */
    public static void shift(JsonNode plan, int weeks) {
        if (weeks == 0) {
            return;
        }
        shiftDays(plan, (long) weeks * DAYS_PER_WEEK);
    }

    private static void shiftDays(JsonNode node, long days) {
        if (node instanceof ObjectNode object) {
            //先複製一份再走訪：走訪中會替換欄位的值
            for (Map.Entry<String, JsonNode> property : List.copyOf(object.properties())) {
                JsonNode value = property.getValue();
                if (isDate(value)) {
                    object.put(property.getKey(), plusDays(value, days));
                } else {
                    shiftDays(value, days);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (int index = 0; index < array.size(); index++) {
                JsonNode value = array.get(index);
                if (isDate(value)) {
                    array.set(index, StringNode.valueOf(plusDays(value, days)));
                } else {
                    shiftDays(value, days);
                }
            }
        }
    }

    private static boolean isDate(JsonNode value) {
        return value.isString() && DATE.matcher(value.stringValue()).matches();
    }

    private static String plusDays(JsonNode value, long days) {
        return LocalDate.parse(value.stringValue()).plusDays(days).toString();
    }
}
