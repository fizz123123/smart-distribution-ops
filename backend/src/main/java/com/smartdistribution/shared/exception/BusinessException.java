package com.smartdistribution.shared.exception;


public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    /**
     * 由其他例外轉成業務錯誤時使用：回給前端的仍是錯誤碼的預設訊息，原本的例外留在 cause 供 log 查證
     *
     * @param errorCode 錯誤碼
     * @param cause     原本的例外
     */
    public BusinessException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getDefaultMessage(), cause);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
