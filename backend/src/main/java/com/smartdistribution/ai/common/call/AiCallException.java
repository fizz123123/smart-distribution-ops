package com.smartdistribution.ai.common.call;

/**
 * 呼叫 AI 失敗；帶著失敗原因，讓呼叫端直接記到紀錄上
 */
public class AiCallException extends RuntimeException {

    private final AiFailureReason reason;

    public AiCallException(AiFailureReason reason, Throwable cause) {
        super(reason.getMessage(), cause);
        this.reason = reason;
    }

    public AiCallException(AiFailureReason reason) {
        super(reason.getMessage());
        this.reason = reason;
    }

    /**
     * @param reason 失敗原因
     * @param detail 補在預設訊息後面的說明，例如不在清單裡的代號
     */
    public AiCallException(AiFailureReason reason, String detail) {
        super(reason.getMessage() + "（" + detail + "）");
        this.reason = reason;
    }

    public AiFailureReason getReason() {
        return reason;
    }

    /**
     * 寫 log 用：一行看得出底層發生什麼事
     *
     * @return 底層例外的類別與訊息，例如 OpenAI 回的錯誤；沒有底層例外時是這個例外自己的訊息，例如不在清單裡的代號
     */
    public String describeCause() {
        Throwable cause = getCause();
        if (cause == null) {
            return getMessage();
        }
        return cause.getClass().getSimpleName() + ": " + cause.getMessage();
    }
}
