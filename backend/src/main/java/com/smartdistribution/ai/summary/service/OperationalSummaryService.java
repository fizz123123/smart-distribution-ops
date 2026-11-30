package com.smartdistribution.ai.summary.service;

import com.smartdistribution.ai.summary.dto.request.GenerateOperationalSummaryRequest;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryListItemResponse;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse;
import com.smartdistribution.shared.web.response.PageResponse;
import org.springframework.data.domain.Pageable;

/**
 * AI 營運摘要在請求內的部分：準備輸入、存成產生中、交給背景，以及查詢
 */
public interface OperationalSummaryService {

    /**
     * 依產生者的分析權限決定包含哪些區塊，讀取分析結果整理成輸入後交給背景產生
     * 同一位使用者已經有產生中的摘要時回 409；一個區塊都看不到時回 403
     *
     * @param request 和儀表板總覽相同的期間與篩選條件
     * @return 剛建立、狀態是 GENERATING 的摘要；前端之後輪詢單筆查詢
     */
    OperationalSummaryResponse generate(GenerateOperationalSummaryRequest request);

    /**
     * 有 AI_SUMMARY_VIEW_ALL 時看全部，否則只看自己產生的
     *
     * @param pageable 分頁與排序，排序已經過白名單檢查
     * @return 一頁摘要，不含輸入與分析項目
     */
    PageResponse<OperationalSummaryListItemResponse> findSummaries(Pageable pageable);

    /**
     * 別人產生的摘要，沒有 AI_SUMMARY_VIEW_ALL 時回 404，不透露那筆存在
     *
     * @param summaryId 摘要 ID
     * @return 完整內容，含輸入快照
     */
    OperationalSummaryResponse findSummary(Long summaryId);
}
