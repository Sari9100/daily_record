package com.familyos.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code POST /me/assistant/chat} 요청(architecture/23 §4.2). */
public record ChatRequest(
        @NotBlank @Size(min = 1, max = 4000) String text
) {
}
