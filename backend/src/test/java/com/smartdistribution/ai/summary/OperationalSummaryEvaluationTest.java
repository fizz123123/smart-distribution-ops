package com.smartdistribution.ai.summary;

import com.smartdistribution.ai.common.call.AiCallResult;
import com.smartdistribution.ai.common.output.Finding;
import com.smartdistribution.ai.common.output.RecommendedAction;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.output.OperationalSummaryOutput;
import com.smartdistribution.ai.summary.worker.OperationalSummaryGenerator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.FactCheckingEvaluator;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用真的 OpenAI 驗收營運摘要的提示詞；平常的 ./mvnw test 會排除 ai-eval 標記，不會執行也不花錢
 *
 * <p>什麼時候跑：改了提示詞、換了模型，或展示前。需要 .env 的 OPENAI_API_KEY 與 Docker，在 backend 底下執行：
 * <pre>
 * ./mvnw test -Dtest=OperationalSummaryEvaluationTest -DexcludedGroups=
 * </pre>
 *
 * <p>做法：
 * <ul>
 *   <li>輸入是固定的展示情境 resources/ai-eval/operational-summary-input.json，不讀資料庫，每次結果可以比較</li>
 *   <li>程式檢查和正式流程相同：必填欄位、來源編號都在來源清單裡；另外要求資料限制不能是空的</li>
 *   <li>FactCheckingEvaluator 再請模型逐項判斷 evidence 是否有輸入支持；只檢查 evidence，因為數字都寫在這裡</li>
 *   <li>產生的摘要與檢查結果寫到 target/ai-eval，作為驗收紀錄</li>
 * </ul>
 *
 * <p>一次約花費 0.05 美元以內：產生摘要一次，加上每一項 evidence 各檢查一次
 */
@Tag("ai-eval")
@SpringBootTest(properties = {
        //換回真的 OpenAI：不建立測試用的 ScriptedChatModel，金鑰從 .env 讀
        "spring.ai.model.chat=openai",
        "spring.ai.openai.api-key=${OPENAI_API_KEY}"
})
@ActiveProfiles("test")
class OperationalSummaryEvaluationTest {

    private static final Path REPORT_DIR = Path.of("target", "ai-eval");

    //評估器只在模型剛好回 yes 時算通過；說明數字可以換寫法，並要求不加標點，避免誤判
    private static final String FACT_CHECK_PROMPT = """
            判斷下面的主張是否有文件支持。
            主張裡的數字可以加上千分位、把小數寫成百分比，或四捨五入到小數一位，這些都算有支持。
            只回答 yes 或 no，不要加任何標點或說明。

            文件：
            {document}

            主張：
            {claim}
            """;

    @Autowired
    private OperationalSummaryGenerator operationalSummaryGenerator;

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    @Autowired
    private JsonMapper jsonMapper;

    @Value("classpath:ai-eval/operational-summary-input.json")
    private Resource scenario;

    @Test
    void summaryCitesOnlyGivenSourcesAndEvidenceIsSupportedByInput() throws IOException {
        //先轉成 record 再轉回 JSON：確認情境檔符合目前的輸入格式，送出的內容也和正式流程一樣
        OperationalSummaryInput input = jsonMapper.readValue(
                scenario.getContentAsString(StandardCharsets.UTF_8),
                OperationalSummaryInput.class
        );
        String inputJson = jsonMapper.writeValueAsString(input);

        AiCallResult<OperationalSummaryOutput> result = operationalSummaryGenerator.generate(inputJson);
        OperationalSummaryOutput output = result.output();

        List<EvidenceCheck> checks = checkEvidences(inputJson, output);
        Path report = writeReport(result, checks);

        assertThat(output.hasRequiredFields()).isTrue();
        assertThat(SourceCatalog.of(input.sources()).unknownRefIds(output.citedRefIds())).isEmpty();
        //情境的本期還沒結束，核准取消額的前期是 0，所以一定要有資料限制
        assertThat(output.dataLimitations()).isNotEmpty();
        assertThat(checks)
                .as("沒有輸入支持的 evidence，詳見 %s", report)
                .filteredOn(check -> !check.supported())
                .isEmpty();
    }

    //每一項的 evidence 各問一次模型：這段主張有沒有輸入支持
    private List<EvidenceCheck> checkEvidences(String inputJson, OperationalSummaryOutput output) {
        FactCheckingEvaluator evaluator = FactCheckingEvaluator.builder(chatClientBuilder)
                .evaluationPrompt(FACT_CHECK_PROMPT)
                .build();
        List<Document> document = List.of(new Document(inputJson));

        List<EvidenceCheck> checks = new ArrayList<>();
        addFindings(checks, "importantChanges", output.importantChanges());
        addFindings(checks, "risks", output.risks());
        addFindings(checks, "possibleCauses", output.possibleCauses());
        for (RecommendedAction action : output.recommendedActions()) {
            checks.add(new EvidenceCheck("recommendedActions", action.title(), action.evidence(), false));
        }

        return checks.stream()
                .map(check -> check.withSupported(
                        evaluator.evaluate(new EvaluationRequest(document, check.evidence())).isPass()
                ))
                .toList();
    }

    private static void addFindings(List<EvidenceCheck> checks, String section, List<Finding> findings) {
        for (Finding finding : findings) {
            checks.add(new EvidenceCheck(section, finding.title(), finding.evidence(), false));
        }
    }

    //檔名帶時間，多次執行的紀錄不會互相覆蓋
    private Path writeReport(AiCallResult<OperationalSummaryOutput> result, List<EvidenceCheck> checks)
            throws IOException {
        Files.createDirectories(REPORT_DIR);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path report = REPORT_DIR.resolve("operational-summary-" + timestamp + ".json");

        EvaluationReport content = new EvaluationReport(
                result.model(),
                OperationalSummaryGenerator.PROMPT_VERSION,
                result.promptTokens(),
                result.completionTokens(),
                result.output(),
                checks
        );
        Files.writeString(report, jsonMapper.writer().withDefaultPrettyPrinter().writeValueAsString(content));

        return report;
    }

    private record EvidenceCheck(
            String section,
            String title,
            String evidence,
            boolean supported
    ) {

        EvidenceCheck withSupported(boolean result) {
            return new EvidenceCheck(section, title, evidence, result);
        }
    }

    private record EvaluationReport(
            String model,
            String promptVersion,
            Integer promptTokens,
            Integer completionTokens,
            OperationalSummaryOutput output,
            List<EvidenceCheck> evidenceChecks
    ) {
    }
}
