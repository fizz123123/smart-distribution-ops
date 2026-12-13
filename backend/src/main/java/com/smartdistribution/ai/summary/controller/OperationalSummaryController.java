package com.smartdistribution.ai.summary.controller;

import com.smartdistribution.ai.summary.dto.request.GenerateOperationalSummaryRequest;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryListItemResponse;
import com.smartdistribution.ai.summary.dto.response.OperationalSummaryResponse;
import com.smartdistribution.ai.summary.service.OperationalSummaryService;
import com.smartdistribution.shared.openapi.ApiTags;
import com.smartdistribution.shared.web.response.PageResponse;
import com.smartdistribution.shared.web.sort.SortWhitelist;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = ApiTags.AI_SUMMARY)
@RequestMapping("/api/v1/ai/operational-summaries")
@RequiredArgsConstructor
public class OperationalSummaryController {

    //摘要清單：依產生時間，新的在前
    private static final SortWhitelist SUMMARY_SORTS = SortWhitelist.builder()
            .field("requestedAt", "requestedAt")
            .defaultSort(Sort.Direction.DESC, "requestedAt")
            .build();

    private final OperationalSummaryService operationalSummaryService;

    //回 202 與產生中的摘要；AI 在背景產生，前端每 3 秒查一次單筆，直到狀態不是 GENERATING
    @PostMapping
    public ResponseEntity<OperationalSummaryResponse> generate(@RequestBody GenerateOperationalSummaryRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(operationalSummaryService.generate(request));
    }

    @GetMapping
    public ResponseEntity<PageResponse<OperationalSummaryListItemResponse>> findSummaries(
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(operationalSummaryService.findSummaries(SUMMARY_SORTS.apply(pageable)));
    }

    @GetMapping("/{summaryId}")
    public ResponseEntity<OperationalSummaryResponse> findSummary(@PathVariable Long summaryId) {
        return ResponseEntity.ok(operationalSummaryService.findSummary(summaryId));
    }
}
