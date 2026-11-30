package com.smartdistribution.ai.assistant.service.impl;

import com.smartdistribution.ai.assistant.dto.request.AskQuestionRequest;
import com.smartdistribution.ai.assistant.dto.response.ConversationListItemResponse;
import com.smartdistribution.ai.assistant.dto.response.ConversationResponse;
import com.smartdistribution.ai.assistant.dto.response.TurnResponse;
import com.smartdistribution.ai.assistant.entity.AssistantConversation;
import com.smartdistribution.ai.assistant.entity.AssistantTurn;
import com.smartdistribution.ai.assistant.generator.AssistantAnswerGenerator;
import com.smartdistribution.ai.assistant.mapper.AssistantMapper;
import com.smartdistribution.ai.assistant.output.AssistantAnswer;
import com.smartdistribution.ai.assistant.repository.AssistantConversationRepository;
import com.smartdistribution.ai.assistant.repository.AssistantTurnRepository;
import com.smartdistribution.ai.assistant.service.AssistantService;
import com.smartdistribution.ai.assistant.tool.AssistantTurnContext;
import com.smartdistribution.ai.common.call.AiCallException;
import com.smartdistribution.ai.common.call.AiCallResult;
import com.smartdistribution.ai.common.call.AiFailureReason;
import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import com.smartdistribution.shared.security.currentuser.CurrentUserProvider;
import com.smartdistribution.shared.web.response.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantServiceImpl implements AssistantService {

    private final AssistantConversationRepository assistantConversationRepository;
    private final AssistantTurnRepository assistantTurnRepository;
    private final AssistantAnswerGenerator assistantAnswerGenerator;
    private final AssistantMapper assistantMapper;
    private final CurrentUserProvider currentUserProvider;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    //NEVER：呼叫 AI 要等十幾秒，不能開著交易佔住資料庫連線；每次存檔都用 repository 自己的短交易
    @Override
    @Transactional(propagation = Propagation.NEVER)
    @PreAuthorize("hasAuthority('AI_ASSISTANT_USE')")
    public ConversationResponse startConversation(AskQuestionRequest request) {
        AssistantConversation conversation = assistantConversationRepository.save(new AssistantConversation(
                currentUserProvider.getCurrentUserId(),
                request.question(),
                clock.instant()
        ));

        AssistantTurn turn = answer(conversation, request.question(), List.of());
        return assistantMapper.toConversation(conversation, List.of(turn));
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    @PreAuthorize("hasAuthority('AI_ASSISTANT_USE')")
    public TurnResponse ask(Long conversationId, AskQuestionRequest request) {
        AssistantConversation conversation = findOwnConversation(conversationId);
        List<AssistantTurn> previousTurns = assistantTurnRepository.findAllByConversationIdOrderByIdAsc(conversationId);

        return assistantMapper.toTurn(answer(conversation, request.question(), previousTurns));
    }

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('AI_ASSISTANT_USE')")
    public PageResponse<ConversationListItemResponse> findConversations(Pageable pageable) {
        return PageResponse.from(assistantConversationRepository
                .findAllByUserId(currentUserProvider.getCurrentUserId(), pageable)
                .map(assistantMapper::toListItem));
    }

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('AI_ASSISTANT_USE')")
    public ConversationResponse findConversation(Long conversationId) {
        AssistantConversation conversation = findOwnConversation(conversationId);

        return assistantMapper.toConversation(
                conversation,
                assistantTurnRepository.findAllByConversationIdOrderByIdAsc(conversationId)
        );
    }

    //別人的對話和不存在一樣回 404，不透露那段對話存在
    private AssistantConversation findOwnConversation(Long conversationId) {
        return assistantConversationRepository
                .findByIdAndUserId(conversationId, currentUserProvider.getCurrentUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.AI_CONVERSATION_NOT_FOUND));
    }

    //一輪問答：呼叫 AI、檢查回答、存紀錄；失敗也存，對話可以繼續問
    private AssistantTurn answer(
            AssistantConversation conversation,
            String question,
            List<AssistantTurn> previousTurns
    ) {
        AssistantTurn turn = new AssistantTurn(
                conversation.getId(),
                question,
                AssistantAnswerGenerator.PROMPT_VERSION,
                clock.instant()
        );
        //前幾輪引用過的來源可以再引用：追問「那他的應收呢？」時，模型不用再查一次客戶
        AssistantTurnContext context = new AssistantTurnContext(SourceCatalog.of(citedSourcesOf(previousTurns)));

        try {
            generate(turn, context);
        } catch (AiCallException exception) {
            //AI 失敗是預期中會發生的事，一行就看得出哪一段對話、什麼原因；完整堆疊在 DEBUG
            log.warn("營運助理對話 {} 的提問失敗：{}，原因：{}", conversation.getId(), exception.getReason(), causeOf(exception));
            log.debug("營運助理對話 {} 的提問失敗的完整堆疊", conversation.getId(), exception);
            fail(turn, context, exception.getReason(), exception.getMessage());
        } catch (RuntimeException exception) {
            log.error("營運助理對話 {} 的提問發生未預期的錯誤", conversation.getId(), exception);
            AiFailureReason reason = AiFailureReason.AI_CALL_FAILED;
            fail(turn, context, reason, reason.getMessage());
        }

        if (!turn.isCompleted()) {
            assistantAnswerGenerator.forgetLastTurn(conversation.getId());
        }
        conversation.asked(turn.getFinishedAt());
        assistantConversationRepository.save(conversation);
        return assistantTurnRepository.save(turn);
    }

    private void generate(AssistantTurn turn, AssistantTurnContext context) {
        AiCallResult<AssistantAnswer> result = assistantAnswerGenerator.answer(
                turn.getConversationId(),
                turn.getQuestion(),
                LocalDate.now(clock),
                context
        );
        AssistantAnswer answer = result.output();
        //先記下 AI 的回應與查過的資料，之後檢查不通過時仍看得到 AI 回了什麼
        turn.recordToolCalls(jsonMapper.writeValueAsString(context.toolCalls()));
        turn.recordAiResponse(
                jsonMapper.writeValueAsString(answer),
                result.model(),
                result.promptTokens(),
                result.completionTokens()
        );

        if (!answer.hasRequiredFields()) {
            throw new AiCallException(AiFailureReason.AI_OUTPUT_INVALID);
        }

        //AI 只能引用這一輪工具查到的、或前幾輪引用過的來源；引用到清單外的編號就整輪不採用
        Set<String> unknownRefIds = context.catalog().unknownRefIds(answer.sourceReferenceIds());
        if (!unknownRefIds.isEmpty()) {
            throw new AiCallException(AiFailureReason.AI_SOURCE_INVALID, String.join("、", unknownRefIds));
        }

        List<SourceReference> cited = context.catalog().referencesOf(answer.sourceReferenceIds());
        turn.complete(jsonMapper.writeValueAsString(cited), clock.instant());
    }

    //失敗也記下查過的資料：例如呼叫到一半逾時，事後仍看得到已經查了什麼
    private void fail(AssistantTurn turn, AssistantTurnContext context, AiFailureReason reason, String message) {
        turn.recordToolCalls(jsonMapper.writeValueAsString(context.toolCalls()));
        turn.fail(reason, message, clock.instant());
    }

    private List<SourceReference> citedSourcesOf(List<AssistantTurn> turns) {
        return turns.stream()
                .filter(AssistantTurn::isCompleted)
                .flatMap(turn -> jsonMapper.readValue(
                        turn.getSourceReferencesJson(),
                        new TypeReference<List<SourceReference>>() {
                        }
                ).stream())
                .toList();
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
