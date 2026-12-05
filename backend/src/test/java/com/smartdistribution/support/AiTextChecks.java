package com.smartdistribution.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 營運摘要與營運助理的手動驗收共用：檢查 AI 寫給人看的文字
 */
public final class AiTextChecks {

    private AiTextChecks() {
    }

    /**
     * @param texts 給人看的文字
     * @param pattern 要找的寫法
     * @return 每個符合的地方一筆：「符合的字：整段文字」
     */
    public static List<String> findMatches(List<String> texts, Pattern pattern) {
        List<String> matches = new ArrayList<>();
        for (String text : texts) {
            Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                matches.add(matcher.group() + "：" + text);
            }
        }
        return matches;
    }

    /**
     * 料號要寫成「料號名稱（料號代碼）」，例如「PVC 水管 4 分（B-200）」：列出前面沒有緊接著「料號名稱（」的料號代碼
     *
     * @param texts 給人看的文字
     * @param nameByCode 料號代碼 → 料號名稱
     * @return 每個只寫料號代碼的地方一筆：「料號代碼：整段文字」
     */
    public static List<String> findBareItemCodes(List<String> texts, Map<String, String> nameByCode) {
        List<String> bare = new ArrayList<>();
        for (String text : texts) {
            nameByCode.forEach((code, name) -> {
                Matcher matcher = Pattern.compile(Pattern.quote(code)).matcher(text);
                while (matcher.find()) {
                    String before = text.substring(0, matcher.start()).stripTrailing();
                    if (!before.endsWith(name + "（") && !before.endsWith(name + "(")) {
                        bare.add(code + "：" + text);
                    }
                }
            });
        }
        return bare;
    }
}
