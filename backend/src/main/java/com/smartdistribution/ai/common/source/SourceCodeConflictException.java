package com.smartdistribution.ai.common.source;

/**
 * 同一次 AI 呼叫裡，同一個代碼或單號對到兩筆不同的資料
 * 公司料號由使用者輸入，理論上可能取成和其他代碼相同的寫法；這時 AI 引用的代號分不出是哪一筆，該次呼叫直接失敗
 */
public class SourceCodeConflictException extends IllegalStateException {

    /**
     * @param code 重複的代號
     * @param registered 先登記的資料
     * @param conflicting 後來登記、對到同一個代號的資料
     */
    public SourceCodeConflictException(String code, SourceReference registered, SourceReference conflicting) {
        super("代號「%s」同時對到 %s（ID %d）與 %s（ID %d），AI 引用時分不出是哪一筆".formatted(
                code,
                registered.type(), registered.id(),
                conflicting.type(), conflicting.id()
        ));
    }
}
