package com.smartdistribution.ai.summary.service.impl;

import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.summary.dto.request.GenerateOperationalSummaryRequest;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryListItemResponse;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse;
import com.smartdistribution.ai.summary.entity.OperationalSummary;
import com.smartdistribution.ai.summary.entity.OperationalSummaryStatus;
import com.smartdistribution.ai.summary.entity.SummarySection;
import com.smartdistribution.ai.summary.input.OperationalSummaryInput;
import com.smartdistribution.ai.summary.mapper.OperationalSummaryInputMapper;
import com.smartdistribution.ai.summary.mapper.OperationalSummaryInputMapper.SummaryFilters;
import com.smartdistribution.ai.summary.mapper.OperationalSummaryMapper;
import com.smartdistribution.ai.summary.repository.OperationalSummaryRepository;
import com.smartdistribution.ai.summary.service.OperationalSummaryMasterData;
import com.smartdistribution.ai.summary.service.OperationalSummaryService;
import com.smartdistribution.ai.summary.worker.OperationalSummaryGenerator;
import com.smartdistribution.ai.summary.worker.OperationalSummaryWorker;
import com.smartdistribution.analytics.common.service.AnalyticsPeriod;
import com.smartdistribution.analytics.cooling.dto.response.CoolingAnalysisResponse;
import com.smartdistribution.analytics.cooling.service.CoolingAnalyticsService;
import com.smartdistribution.analytics.receivable.dto.response.ReceivableAnalysisResponse;
import com.smartdistribution.analytics.receivable.service.ReceivableAnalyticsService;
import com.smartdistribution.analytics.sales.dto.response.SalesAnalysisResponse;
import com.smartdistribution.analytics.sales.service.SalesAnalyticsService;
import com.smartdistribution.analytics.shortage.dto.response.ShortageAnalysisResponse;
import com.smartdistribution.analytics.shortage.service.ShortageAnalyticsService;
import com.smartdistribution.identity.service.UserDirectoryService;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import com.smartdistribution.shared.security.currentuser.CurrentUserProvider;
import com.smartdistribution.shared.security.userdetails.CustomUserDetails;
import com.smartdistribution.shared.web.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OperationalSummaryServiceImpl implements OperationalSummaryService {

    private static final String VIEW_ALL_PERMISSION = "AI_SUMMARY_VIEW_ALL";

    private final OperationalSummaryRepository operationalSummaryRepository;
    private final SalesAnalyticsService salesAnalyticsService;
    private final ShortageAnalyticsService shortageAnalyticsService;
    private final CoolingAnalyticsService coolingAnalyticsService;
    private final ReceivableAnalyticsService receivableAnalyticsService;
    private final OperationalSummaryInputMapper operationalSummaryInputMapper;
    private final OperationalSummaryMasterData operationalSummaryMasterData;
    private final OperationalSummaryMapper operationalSummaryMapper;
    private final OperationalSummaryWorker operationalSummaryWorker;
    private final CurrentUserProvider currentUserProvider;
    private final UserDirectoryService userDirectoryService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    //NEVER：這個方法不能在交易裡執行。存好的 GENERATING 紀錄要先 commit 才交給背景，否則背景可能讀不到；
    //測試的背景在同一個執行緒同步執行，就算包進交易也照樣通過，所以用 NEVER 明確擋住，不靠註解提醒
    @Override
    @Transactional(propagation = Propagation.NEVER)
    @PreAuthorize("hasAuthority('AI_SUMMARY_GENERATE')")
    public OperationalSummaryResponse generate(GenerateOperationalSummaryRequest request) {
        CustomUserDetails user = currentUserProvider.getCurrentUserDetails();
        List<SummarySection> sections = visibleSections(user);
        if (sections.isEmpty()) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        LocalDate today = LocalDate.now(clock);
        AnalyticsPeriod period = AnalyticsPeriod.resolve(request.from(), request.to(), today);

        //避免連點重複產生、多花費用
        if (operationalSummaryRepository.existsByRequestedByAndStatus(
                user.getUserId(), OperationalSummaryStatus.GENERATING
        )) {
            throw new BusinessException(ErrorCode.AI_SUMMARY_IN_PROGRESS);
        }

        SourceCatalog catalog = new SourceCatalog();
        OperationalSummaryInput input = buildInput(request, sections, period, today, catalog);
        OperationalSummary summary = operationalSummaryRepository.save(new OperationalSummary(
                period.from(),
                period.to(),
                period.previousFrom(),
                period.previousTo(),
                request.customerId(),
                request.companyItemId(),
                request.responsibleSalesUserId(),
                sections,
                jsonMapper.writeValueAsString(input),
                jsonMapper.writeValueAsString(catalog.references()),
                OperationalSummaryGenerator.PROMPT_VERSION,
                user.getUserId(),
                clock.instant()
        ));

        operationalSummaryWorker.generateAsync(summary.getId());
        return operationalSummaryMapper.toResponse(summary, user.getName());
    }

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('AI_SUMMARY_GENERATE', 'AI_SUMMARY_VIEW_ALL')")
    public PageResponse<OperationalSummaryListItemResponse> findSummaries(Pageable pageable) {
        CustomUserDetails user = currentUserProvider.getCurrentUserDetails();
        Page<OperationalSummary> summaries = user.hasAuthority(VIEW_ALL_PERMISSION)
                ? operationalSummaryRepository.findAll(pageable)
                : operationalSummaryRepository.findAllByRequestedBy(user.getUserId(), pageable);

        Map<Long, String> names = userDirectoryService.findNamesByIds(
                summaries.map(OperationalSummary::getRequestedBy).toSet()
        );

        return PageResponse.from(summaries.map(
                summary -> operationalSummaryMapper.toListItem(summary, names.get(summary.getRequestedBy()))
        ));
    }

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('AI_SUMMARY_GENERATE', 'AI_SUMMARY_VIEW_ALL')")
    public OperationalSummaryResponse findSummary(Long summaryId) {
        CustomUserDetails user = currentUserProvider.getCurrentUserDetails();

        OperationalSummary summary = operationalSummaryRepository.findById(summaryId)
                .filter(found -> user.hasAuthority(VIEW_ALL_PERMISSION)
                        || found.getRequestedBy().equals(user.getUserId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.AI_SUMMARY_NOT_FOUND));

        return operationalSummaryMapper.toResponse(summary, userDirectoryService.findName(summary.getRequestedBy()));
    }

    //看得到哪個分析，摘要就包含哪個區塊
    private static List<SummarySection> visibleSections(CustomUserDetails user) {
        return Arrays.stream(SummarySection.values())
                .filter(section -> section.getPermissionCodes().stream().anyMatch(user::hasAuthority))
                .toList();
    }

    /**
     * 呼叫和儀表板相同的分析服務；前端的條件原樣傳入，由各服務自己解讀期間與資料範圍，數字才會和畫面一致
     * 各服務仍會檢查權限，所以這裡就算判斷錯區塊，也拿不到看不到的資料
     */
    private OperationalSummaryInput buildInput(
            GenerateOperationalSummaryRequest request,
            List<SummarySection> sections,
            AnalyticsPeriod period,
            LocalDate today,
            SourceCatalog catalog
    ) {
        //先讀篩選的客戶與料號：找不到就不必查分析
        SummaryFilters filters = new SummaryFilters(
                operationalSummaryMasterData.findCustomer(request.customerId()),
                operationalSummaryMasterData.findCompanyItem(request.companyItemId()),
                request.responsibleSalesUserId() != null
        );

        SalesAnalysisResponse sales = sections.contains(SummarySection.SALES)
                ? salesAnalyticsService.findSalesAnalysis(
                        request.from(),
                        request.to(),
                        request.customerId(),
                        request.companyItemId(),
                        request.responsibleSalesUserId()
                )
                : null;

        ShortageAnalysisResponse shortage = sections.contains(SummarySection.SHORTAGE)
                ? shortageAnalyticsService.findShortageAnalysis(request.companyItemId())
                : null;

        //和總覽相同，交易降溫以今天為準
        CoolingAnalysisResponse cooling = sections.contains(SummarySection.CUSTOMER_COOLING)
                ? coolingAnalyticsService.findCoolingAnalysis(
                        null,
                        request.from(),
                        request.to(),
                        request.customerId(),
                        request.responsibleSalesUserId()
                )
                : null;

        ReceivableAnalysisResponse receivable = sections.contains(SummarySection.RECEIVABLE)
                ? receivableAnalyticsService.findReceivableAnalysis(
                        request.customerId(),
                        request.responsibleSalesUserId()
                )
                : null;

        return operationalSummaryInputMapper.toInput(
                period, today, filters, sections, sales, shortage, cooling, receivable, catalog
        );
    }
}
