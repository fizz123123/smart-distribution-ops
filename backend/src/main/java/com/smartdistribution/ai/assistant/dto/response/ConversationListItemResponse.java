package com.smartdistribution.ai.assistant.dto.response;

import java.time.Instant;

public record ConversationListItemResponse(
        Long id,
        String title,
        Instant createdAt,
        Instant lastAskedAt
) {
}
