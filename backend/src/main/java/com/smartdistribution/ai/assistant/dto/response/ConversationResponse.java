package com.smartdistribution.ai.assistant.dto.response;

import java.time.Instant;
import java.util.List;

public record ConversationResponse(
        Long id,
        String title,
        Instant createdAt,
        Instant lastAskedAt,
        List<TurnResponse> turns //依提問順序
) {
}
