package com.smartdistribution.ai.summary;

import com.smartdistribution.ai.common.call.AiCallResult;
import com.smartdistribution.ai.common.output.Finding;
import com.smartdistribution.ai.common.output.RecommendedAction;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.common.source.SourceType;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.smartdistribution.support.AiTextChecks.findBareItemCodes;
import static com.smartdistribution.support.AiTextChecks.findMatches;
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
 *   <li>程式檢查和正式流程相同：必填欄位、引用的代號都在來源清單裡；另外要求資料限制不能是空的</li>
 *   <li>給人看的文字不能出現英文代碼、欄位名稱或改版前的來源編號（例如 SO:345）：用正規表示式檢查，不靠模型判斷；
 *       backlog 這類一般英文詞只記在報告，不算失敗，因為不影響判讀，模型偶爾仍會寫</li>
 *   <li>只記在報告、不算失敗的寫法（D-104）：客戶代碼、供應商代碼寫進給人看的文字（提示詞要求只寫名稱）；
 *       料號沒有寫成「料號名稱（料號代碼）」，只寫了料號代碼。單號本來就該寫，不算</li>
 *   <li>FactCheckingEvaluator 再請模型逐項判斷 evidence 是否有輸入支持；只檢查 evidence，因為數字都寫在這裡。
 *       它只看數字有沒有根據，抓不到自己加總或編造關係這類違規，所以報告仍要人工看過</li>
 *   <li>產生的摘要與檢查結果寫到 backend/ai-eval-reports，作為驗收紀錄；不放 target，mvn clean 才不會清掉，
 *       也不進 git</li>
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

    //相對於執行 mvnw 的 backend 資料夾
    private static final Path REPORT_DIR = Path.of("ai-eval-reports");

    //給人看的文字不能出現的寫法：PO_NOT_APPROVED 這類代碼、availableQty 這類欄位名稱、SO:345 這類改版前的來源編號
    //改版前的來源編號已經不在模型看得到的任何地方，出現就代表有地方漏改
    private static final Pattern CODE_LEAK = Pattern.compile(
            "\\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\\b"
                    + "|\\b[a-z]+[A-Z][A-Za-z]*\\b"
                    + "|\\b(?:CUSTOMER|ITEM|SUPPLIER|SO|PO|RECEIVABLE):\\d+"
    );

    //只記在報告的寫法：backlog、lead time 這類一般英文詞；全大寫的 PVC、SO 是業務上本來就這樣叫，不算
    private static final Pattern ENGLISH_WORD = Pattern.compile("\\b[a-z]{4,}\\b");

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

    //這份輸入的來源清單；正式流程存在摘要紀錄，不放進輸入
    @Value("classpath:ai-eval/operational-summary-sources.json")
    private Resource scenarioSources;

    @Test
    void summaryCitesOnlyGivenSourcesAndEvidenceIsSupportedByInput() throws IOException {
        //先轉成 record 再轉回 JSON：確認情境檔符合目前的輸入格式，送出的內容也和正式流程一樣
        OperationalSummaryInput input = jsonMapper.readValue(
                scenario.getContentAsString(StandardCharsets.UTF_8),
                OperationalSummaryInput.class
        );
        String inputJson = jsonMapper.writeValueAsString(input);

        //只量產生摘要的時間，也就是使用者實際要等的時間；後面逐項檢查 evidence 的時間不算
        long startedAt = System.nanoTime();
        AiCallResult<OperationalSummaryOutput> result = operationalSummaryGenerator.generate(inputJson);
        long generationMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
        OperationalSummaryOutput output = result.output();

        SourceCatalog catalog = SourceCatalog.fromJson(
                scenarioSources.getContentAsString(StandardCharsets.UTF_8),
                jsonMapper
        );
        List<EvidenceCheck> checks = checkEvidences(inputJson, output);
        List<String> texts = textsOf(output);
        List<String> codeLeaks = findMatches(texts, CODE_LEAK);
        List<String> englishWords = findMatches(texts, ENGLISH_WORD);
        List<String> masterCodesInText = findMatches(texts, masterCodesOf(catalog));
        List<String> bareItemCodes = findBareItemCodes(texts, itemNamesOf(catalog));
        Path report = writeReport(
                result, generationMillis, checks, codeLeaks, englishWords, masterCodesInText, bareItemCodes
        );

        assertThat(output.hasRequiredFields()).isTrue();
        assertThat(catalog.unknownRefIds(output.citedRefIds())).isEmpty();
        //情境的本期還沒結束，核准取消額的前期是 0，所以一定要有資料限制
        assertThat(output.dataLimitations()).isNotEmpty();
        assertThat(codeLeaks).as("給人看的文字出現代碼或欄位名稱，詳見 %s", report).isEmpty();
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

    //只記在報告：來源清單裡客戶與供應商的代碼；料號代碼另外檢查寫法，單據的單號本來就該寫
    private static Pattern masterCodesOf(SourceCatalog catalog) {
        Set<SourceType> masterTypes = Set.of(SourceType.CUSTOMER, SourceType.SUPPLIER);
        String codes = catalog.references().stream()
                .filter(reference -> masterTypes.contains(reference.type()))
                .map(reference -> Pattern.quote(reference.code()))
                .collect(Collectors.joining("|"));

        //清單裡沒有主檔時，用永遠比對不到的寫法
        return Pattern.compile(codes.isEmpty() ? "(?!)" : codes);
    }

    private static Map<String, String> itemNamesOf(SourceCatalog catalog) {
        return catalog.references().stream()
                .filter(reference -> reference.type() == SourceType.ITEM)
                .collect(Collectors.toMap(SourceReference::code, SourceReference::name));
    }

    //每一段給人看的文字都檢查；sourceReferenceIds 本來就是代號，不檢查
    private static List<String> textsOf(OperationalSummaryOutput output) {
        List<String> texts = new ArrayList<>();
        texts.add(output.executiveSummary());
        texts.addAll(output.dataLimitations());
        Stream.of(output.importantChanges(), output.risks(), output.possibleCauses())
                .flatMap(List::stream)
                .forEach(finding -> texts.addAll(List.of(finding.title(), finding.description(), finding.evidence())));
        output.recommendedActions()
                .forEach(action -> texts.addAll(List.of(action.title(), action.description(), action.evidence())));
        return texts;
    }

    private static void addFindings(List<EvidenceCheck> checks, String section, List<Finding> findings) {
        for (Finding finding : findings) {
            checks.add(new EvidenceCheck(section, finding.title(), finding.evidence(), false));
        }
    }

    //檔名帶時間，多次執行的紀錄不會互相覆蓋
    private Path writeReport(
            AiCallResult<OperationalSummaryOutput> result,
            long generationMillis,
            List<EvidenceCheck> checks,
            List<String> codeLeaks,
            List<String> englishWords,
            List<String> masterCodesInText,
            List<String> bareItemCodes
    ) throws IOException {
        Files.createDirectories(REPORT_DIR);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path report = REPORT_DIR.resolve("operational-summary-" + timestamp + ".json");

        EvaluationReport content = new EvaluationReport(
                result.model(),
                OperationalSummaryGenerator.PROMPT_VERSION,
                generationMillis,
                result.promptTokens(),
                result.completionTokens(),
                result.output(),
                checks,
                codeLeaks,
                englishWords,
                masterCodesInText,
                bareItemCodes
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
            long generationMillis,
            Integer promptTokens,
            Integer completionTokens,
            OperationalSummaryOutput output,
            List<EvidenceCheck> evidenceChecks,
            List<String> codeLeaks,
            List<String> englishWords,
            List<String> masterCodesInText,
            List<String> bareItemCodes
    ) {
    }
}
