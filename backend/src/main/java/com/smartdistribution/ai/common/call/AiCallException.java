package com.smartdistribution.ai.common.call;

/**
 * 呼叫 AI 失敗；帶著失敗原因，讓背景工作直接記到紀錄上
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
     * @param detail 補在預設訊息後面的說明，例如不合法的來源編號
     */
    public AiCallException(AiFailureReason reason, String detail) {
        super(reason.getMessage() + "（" + detail + "）");
        this.reason = reason;
    }

    public AiFailureReason getReason() {
        return reason;
    }
}
