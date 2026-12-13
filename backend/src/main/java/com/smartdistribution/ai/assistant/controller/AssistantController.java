package com.smartdistribution.ai.assistant.controller;

import com.smartdistribution.ai.assistant.dto.request.AskQuestionRequest;
import com.smartdistribution.ai.assistant.dto.response.ConversationListItemResponse;
import com.smartdistribution.ai.assistant.dto.response.ConversationResponse;
import com.smartdistribution.ai.assistant.dto.response.TurnResponse;
import com.smartdistribution.ai.assistant.service.AssistantService;
import com.smartdistribution.shared.openapi.ApiTags;
import com.smartdistribution.shared.web.response.PageResponse;
import com.smartdistribution.shared.web.sort.SortWhitelist;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@Tag(name = ApiTags.AI_ASSISTANT)
@RequestMapping("/api/v1/ai/assistant/conversations")
@RequiredArgsConstructor
public class AssistantController {

    //對話清單：依最後提問時間，新的在前
    private static final SortWhitelist CONVERSATION_SORTS = SortWhitelist.builder()
            .field("lastAskedAt", "lastAskedAt")
            .defaultSort(Sort.Direction.DESC, "lastAskedAt")
            .build();

    private final AssistantService assistantService;

    //同步回答：AI 查完資料、寫好回答才回應，一般 5～15 秒；AI 失敗時照樣回 201，那一輪是 FAILED
    @PostMapping
    public ResponseEntity<ConversationResponse> startConversation(@Valid @RequestBody AskQuestionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(assistantService.startConversation(request));
    }

    @PostMapping("/{conversationId}/turns")
    public ResponseEntity<TurnResponse> ask(
            @PathVariable Long conversationId,
            @Valid @RequestBody AskQuestionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(assistantService.ask(conversationId, request));
    }

    @GetMapping
    public ResponseEntity<PageResponse<ConversationListItemResponse>> findConversations(
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(assistantService.findConversations(CONVERSATION_SORTS.apply(pageable)));
    }

    @GetMapping("/{conversationId}")
    public ResponseEntity<ConversationResponse> findConversation(@PathVariable Long conversationId) {
        return ResponseEntity.ok(assistantService.findConversation(conversationId));
    }
}
