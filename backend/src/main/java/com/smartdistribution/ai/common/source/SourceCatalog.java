package com.smartdistribution.ai.common.source;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 一次 AI 呼叫可以引用的來源清單
 * 整理輸入時，每放進一個客戶、料號或單據就登記一次，拿到它的編號放進輸入；
 * AI 回來後只接受清單裡有的編號，AI 自己編出來的編號不算數
 */
public class SourceCatalog {

    //依登記順序保存，送給 AI 的清單順序固定
    private final Map<String, SourceReference> references = new LinkedHashMap<>();

    /**
     * 用存下來的來源清單重建，背景工作檢查 AI 的輸出時用
     *
     * @param references 整理輸入時產生的來源清單；null 視為沒有來源
     * @return 內容相同的來源清單
     */
    public static SourceCatalog of(List<SourceReference> references) {
        SourceCatalog catalog = new SourceCatalog();
        //輸入格式改版前存的紀錄讀不到來源清單，當成沒有來源
        if (references == null) {
            return catalog;
        }
        references.forEach(reference -> catalog.references.putIfAbsent(reference.refId(), reference));

        return catalog;
    }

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

    /**
     * 找出 AI 引用了、但不在清單裡的編號
     *
     * @param refIds AI 輸出裡引用的所有編號
     * @return 不合法的編號，不重複；全部合法時是空的
     */
    public Set<String> unknownRefIds(Collection<String> refIds) {
        return refIds.stream()
                .filter(refId -> !references.containsKey(refId))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 把 AI 引用的編號換成前端組連結用的來源；不在清單裡的編號略過
     *
     * @param refIds AI 輸出裡引用的編號
     * @return 被引用到的來源，依登記順序排列，不重複
     */
    public List<SourceReference> referencesOf(Collection<String> refIds) {
        Set<String> cited = Set.copyOf(refIds);

        return references.values().stream()
                .filter(reference -> cited.contains(reference.refId()))
                .toList();
    }
}
