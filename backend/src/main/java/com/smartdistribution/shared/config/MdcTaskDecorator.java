package com.smartdistribution.shared.config;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 把交出工作那一刻的 MDC（例如 RequestIdFilter 放的 traceId）帶到 @Async 的背景執行緒
 * MDC 只存在原本的執行緒；沒有這個的話，AI 摘要的背景產生、寄通知信這些 log 的 traceId 都是「-」，對不回是哪一個請求
 * Spring Boot 會把唯一的 TaskDecorator bean 套用到自動建立的 @Async 執行緒池，不用另外設定
 */
@Component
public class MdcTaskDecorator implements TaskDecorator {

    /**
     * @param runnable 要交給背景執行的工作
     * @return 執行前換上交出工作時的 MDC、結束後換回原本內容的工作
     */
    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> submitted = MDC.getCopyOfContextMap();

        return () -> {
            //執行緒池的執行緒會重複使用；同步執行時又是同一條執行緒，所以結束後換回原本的內容，不直接清空
            Map<String, String> previous = MDC.getCopyOfContextMap();
            replaceContext(submitted);
            try {
                runnable.run();
            } finally {
                replaceContext(previous);
            }
        };
    }

    private static void replaceContext(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
