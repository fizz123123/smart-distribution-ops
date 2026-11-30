package com.smartdistribution.ai.summary.worker;

import com.smartdistribution.ai.common.call.AiCallException;
import com.smartdistribution.ai.common.call.AiCallResult;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.output.OperationalSummaryOutput;
import com.smartdistribution.ai.summary.repository.OperationalSummaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.Set;

/**
 * 營運摘要的背景部分：呼叫 AI、檢查輸出、更新紀錄
 * 在背景執行緒執行，沒有登入者；需要的資料都在請求內準備好、存在紀錄的輸入裡
 * 呼叫 AI 時不在任何資料庫交易裡，最後存回結果才用一個短交易
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OperationalSummaryWorker {

    private final OperationalSummaryRepository operationalSummaryRepository;
    private final OperationalSummaryGenerator operationalSummaryGenerator;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * 產生摘要並存回結果；任何例外都在這裡接住並記為 FAILED，紀錄不會停在 GENERATING
     *
     * @param summaryId 請求內已經存好、狀態是 GENERATING 的摘要
     */
    @Async
    public void generateAsync(Long summaryId) {
        OperationalSummary summary = operationalSummaryRepository.findById(summaryId).orElse(null);
        if (summary == null || !summary.isGenerating()) {
            log.warn("營運摘要 {} 不存在或已經結束，不再產生", summaryId);
            return;
        }

        try {
            generate(summary);
        } catch (AiCallException exception) {
            //AI 失敗是預期中會發生的事，一行就看得出哪一筆、什麼原因；要看完整堆疊時把 com.smartdistribution.ai 調到 DEBUG
            log.warn("營運摘要 {} 產生失敗：{}，原因：{}", summaryId, exception.getReason(), causeOf(exception));
            log.debug("營運摘要 {} 產生失敗的完整堆疊", summaryId, exception);
            summary.fail(exception.getReason(), exception.getMessage(), clock.instant());
        } catch (RuntimeException exception) {
            //程式本身的問題也要收尾，否則前端會一直輪詢下去
            log.error("營運摘要 {} 產生時發生未預期的錯誤", summaryId, exception);
            AiFailureReason reason = AiFailureReason.AI_CALL_FAILED;
            summary.fail(reason, reason.getMessage(), clock.instant());
        }

        //summary 是在交易外讀出來的，save 會在自己的交易裡把變更寫回去
        operationalSummaryRepository.save(summary);
    }

    private void generate(OperationalSummary summary) {
        AiCallResult<OperationalSummaryOutput> result = operationalSummaryGenerator.generate(summary.getInputJson());
        OperationalSummaryOutput output = result.output();
        //先記下 AI 的回應，之後檢查不通過時仍看得到 AI 回了什麼
        summary.recordAiResponse(
                jsonMapper.writeValueAsString(output),
                result.model(),
                result.promptTokens(),
                result.completionTokens()
        );

        if (!output.hasRequiredFields()) {
            throw new AiCallException(AiFailureReason.AI_OUTPUT_INVALID);
        }

        //AI 只能引用這次輸入的來源清單裡有的編號，引用到清單外的編號就整份不採用
        OperationalSummaryInput input = jsonMapper.readValue(summary.getInputJson(), OperationalSummaryInput.class);
        Set<String> unknownRefIds = SourceCatalog.of(input.sources()).unknownRefIds(output.citedRefIds());
        if (!unknownRefIds.isEmpty()) {
            throw new AiCallException(AiFailureReason.AI_SOURCE_INVALID, String.join("、", unknownRefIds));
        }

        summary.complete(clock.instant());
    }

    //例如 OpenAI 回的錯誤訊息；沒有底層例外時就是我們自己的訊息，例如不合法的來源編號
    private static String causeOf(AiCallException exception) {
        Throwable cause = exception.getCause();
        if (cause == null) {
            return exception.getMessage();
        }
        return cause.getClass().getSimpleName() + ": " + cause.getMessage();
    }
}
