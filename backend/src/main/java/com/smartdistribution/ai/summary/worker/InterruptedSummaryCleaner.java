package com.smartdistribution.ai.summary.worker;

import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import com.smartdistribution.ai.summary.repository.OperationalSummaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * 啟動時收尾：背景工作只存在記憶體裡，應用程式中途重啟的話，那筆摘要會永遠停在 GENERATING
 * 目前只有一台應用程式，啟動時還在 GENERATING 的一定是上次中斷的
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterruptedSummaryCleaner {

    private final OperationalSummaryRepository operationalSummaryRepository;
    private final Clock clock;

    /**
     * 把所有 GENERATING 的摘要改成 FAILED、原因 INTERRUPTED
     */
    @Transactional
    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedSummaries() {
        List<OperationalSummary> interrupted = operationalSummaryRepository
                .findAllByStatus(OperationalSummaryStatus.GENERATING);
        if (interrupted.isEmpty()) {
            return;
        }

        Instant now = clock.instant();
        AiFailureReason reason = AiFailureReason.INTERRUPTED;
        interrupted.forEach(summary -> summary.fail(reason, reason.getMessage(), now));
        log.warn("{} 筆營運摘要在上次關閉前沒有產生完，已改成失敗", interrupted.size());
    }
}
