package com.smartdistribution.shared.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 背景執行緒拿得到交出工作時的 traceId，做完不會留給下一個工作
 */
class MdcTaskDecoratorTest {

    private final MdcTaskDecorator decorator = new MdcTaskDecorator();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void backgroundThreadGetsTheTraceIdOfTheRequest() throws Exception {
        //只有一條執行緒，第二個工作一定在同一條執行緒上執行
        ExecutorService pool = Executors.newSingleThreadExecutor();
        AtomicReference<String> inTask = new AtomicReference<>();
        AtomicReference<String> inNextTask = new AtomicReference<>("not run");

        try {
            MDC.put("traceId", "trace-1");
            Runnable task = decorator.decorate(() -> inTask.set(MDC.get("traceId")));
            MDC.clear();
            Runnable next = decorator.decorate(() -> inNextTask.set(MDC.get("traceId")));

            pool.submit(task).get();
            pool.submit(next).get();
        } finally {
            pool.shutdown();
        }

        assertThat(inTask.get()).isEqualTo("trace-1");
        //交出時沒有 traceId 的工作，不會拿到上一個工作留下的
        assertThat(inNextTask.get()).isNull();
    }

    @Test
    void sameThreadKeepsItsOwnContextAfterTheTask() {
        //測試環境的 @Async 是同步執行，工作和請求在同一條執行緒
        MDC.put("traceId", "request");
        Runnable task = decorator.decorate(() -> MDC.put("traceId", "changed-in-task"));

        task.run();

        assertThat(MDC.get("traceId")).isEqualTo("request");
    }
}
