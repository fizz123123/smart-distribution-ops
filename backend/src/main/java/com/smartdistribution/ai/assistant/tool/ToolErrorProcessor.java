package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.common.source.SourceCodeConflictException;
import com.smartdistribution.shared.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * 工具執行失敗時交回模型的訊息；這個 bean 取代 Spring AI 預設的處理方式
 * 回傳的字串會當成工具結果送給模型，模型可以換參數重查，或告訴使用者查不到；不中斷整輪提問
 * Spring AI 預設直接用例外訊息，權限不足時會是英文的 Access Denied，所以這裡換成中文
 */
@Slf4j
@Component
public class ToolErrorProcessor implements ToolExecutionExceptionProcessor {

    public static final String ACCESS_DENIED = "你的帳號沒有權限查看這項資料";
    public static final String UNEXPECTED = "查詢時發生錯誤，這項資料暫時查不到";

    /**
     * @param exception Spring AI 包裝過的例外，原本的例外在 getCause()
     * @return 交回模型的訊息
     * @throws SourceCodeConflictException 代號重複，往外丟讓這一輪失敗
     */
    @Override
    public String process(ToolExecutionException exception) {
        Throwable cause = exception.getCause();
        //代號重複時這一輪的來源分不清楚，不交回模型讓它繼續，直接讓整輪失敗
        if (cause instanceof SourceCodeConflictException conflict) {
            throw conflict;
        }
        if (cause instanceof AccessDeniedException) {
            return ACCESS_DENIED;
        }
        //這兩種的訊息本來就是中文，例如期間不合法、找不到訂單、來源編號格式不對
        if (cause instanceof BusinessException || cause instanceof IllegalArgumentException) {
            return cause.getMessage();
        }

        log.error("營運助理的工具 {} 發生未預期的錯誤", exception.getToolDefinition().name(), exception);
        return UNEXPECTED;
    }
}
