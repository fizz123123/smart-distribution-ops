package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.common.source.SourceType;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工具參數的說明，以及模型帶來的參數 → 服務要的型別
 * 參數不合法時丟 IllegalArgumentException，訊息由 ToolErrorProcessor 原樣交回模型，讓它換參數重查
 */
final class ToolParams {

    //各工具共用的參數說明；模型靠這些說明決定怎麼帶參數
    static final String FROM = "本期起日，格式 yyyy-MM-dd；起訖日都不帶就是本月至今";
    static final String TO = "本期迄日，格式 yyyy-MM-dd；要和起日一起帶";
    static final String CUSTOMER = "只看這個客戶：客戶的來源編號，例如 CUSTOMER:12；不帶就是全部客戶";
    static final String ITEM = "只看這個料號：料號的來源編號，例如 ITEM:7；不帶就是全部料號";

    private ToolParams() {
    }

    //來源編號 → ID；沒帶就是不篩選
    static Long idOf(String refId, SourceType type) {
        return refId == null || refId.isBlank() ? null : type.idOf(refId);
    }

    //日期用字串收，不用 LocalDate，避免 schema 的日期格式和模型對不上；沒帶就交給服務用預設期間
    static LocalDate dateOf(String date) {
        if (date == null || date.isBlank()) {
            return null;
        }

        try {
            return LocalDate.parse(date.strip());
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("日期「" + date + "」的格式不對，要像 2026-11-01");
        }
    }

    //記錄用的參數：名稱、值、名稱、值……；沒帶的參數不列
    static Map<String, String> arguments(Object... namesAndValues) {
        Map<String, String> arguments = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            Object value = namesAndValues[i + 1];
            if (value != null && !value.toString().isBlank()) {
                arguments.put(namesAndValues[i].toString(), value.toString());
            }
        }
        return arguments;
    }
}
