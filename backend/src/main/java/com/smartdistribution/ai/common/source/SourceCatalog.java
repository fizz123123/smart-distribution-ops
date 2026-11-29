package com.smartdistribution.ai.common.source;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次 AI 呼叫可以引用的來源清單
 * 整理輸入時，每放進一個客戶、料號或單據就登記一次，拿到它的編號放進輸入；
 * AI 回來後只接受清單裡有的編號，AI 自己編出來的編號不算數
 */
public class SourceCatalog {

    //依登記順序保存，送給 AI 的清單順序固定
    private final Map<String, SourceReference> references = new LinkedHashMap<>();

    /**
     * 登記一個來源；同一筆資料登記多次只會留一份
     *
     * @param type 來源類型
     * @param id 資料的 ID
     * @param code 代碼或單號
     * @param name 名稱，單據沒有名稱時傳 null
     * @return 來源編號，例如 CUSTOMER:12
     */
    public String register(SourceType type, Long id, String code, String name) {
        String refId = type.refIdOf(id);
        references.putIfAbsent(refId, new SourceReference(refId, type, id, code, name));

        return refId;
    }

    /**
     * 目前登記的所有來源
     *
     * @return 依登記順序排列的來源
     */
    public List<SourceReference> references() {
        return List.copyOf(references.values());
    }
}
