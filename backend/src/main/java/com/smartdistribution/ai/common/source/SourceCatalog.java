package com.smartdistribution.ai.common.source;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 一次 AI 呼叫可以引用的來源清單
 * 整理輸入時，每放進一個客戶、料號或單據就登記一次；AI 用代碼或單號引用來源，例如 CUS-000012、SO-000345，
 * 不另外編一套來源編號：模型只看得到畫面上本來就有的代號，就算寫進給人看的文字也看得懂（D-104）
 * AI 回來後只接受清單裡有的代號，AI 自己編出來的不算數
 */
public class SourceCatalog {

    //依登記順序保存，送給 AI 的清單順序固定
    private final Map<String, SourceReference> references = new LinkedHashMap<>();

    /**
     * 用存下來的來源清單重建，背景工作檢查 AI 的輸出時用
     * 不檢查代號重複：登記時已經檢查過；改版前存的紀錄是舊格式的編號，也照樣讀得進來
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
     * 用存成 JSON 的來源清單重建
     *
     * @param json 來源清單的 JSON；null 視為沒有來源，例如改版前存的紀錄
     * @param jsonMapper 轉換用的 JsonMapper
     * @return 內容相同的來源清單
     */
    public static SourceCatalog fromJson(String json, JsonMapper jsonMapper) {
        if (json == null) {
            return new SourceCatalog();
        }

        return of(jsonMapper.readValue(json, new TypeReference<List<SourceReference>>() {
        }));
    }

    /**
     * 登記一個來源；同一筆資料登記多次只會留一份
     *
     * @param type 來源類型
     * @param id 資料的 ID
     * @param code 代碼或單號，就是 AI 引用這筆資料用的代號
     * @param name 名稱，單據沒有名稱時傳 null
     * @return 代號，也就是 code
     * @throws SourceCodeConflictException 同一個代號已經登記成另一筆資料
     */
    public String register(SourceType type, Long id, String code, String name) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("%s（ID %d）沒有代碼或單號，不能當成 AI 的來源".formatted(type, id));
        }

        SourceReference reference = new SourceReference(code, type, id, code, name);
        SourceReference registered = references.putIfAbsent(code, reference);
        if (registered != null && (registered.type() != type || !registered.id().equals(id))) {
            throw new SourceCodeConflictException(code, registered, reference);
        }

        return code;
    }

    /**
     * 依代號找已登記的來源；營運助理的工具把模型帶的參數換成 ID 時用
     *
     * @param refId 代碼或單號，例如 CUS-000012
     * @param type 參數要的類型
     * @return 這個代號登記的來源；沒登記過或類型不同時是空的
     */
    public Optional<SourceReference> find(String refId, SourceType type) {
        return Optional.ofNullable(references.get(refId))
                .filter(reference -> reference.type() == type);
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
