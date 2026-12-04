package com.smartdistribution.ai.assistant.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AskQuestionRequest(
        @NotBlank
        @Size(max = 500)
        String question
) {
}
