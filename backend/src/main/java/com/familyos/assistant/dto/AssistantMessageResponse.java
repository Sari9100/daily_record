package com.familyos.assistant.dto;

import java.time.Instant;

/** {@code GET /me/assistant/messages} 응답 1건. */
public record AssistantMessageResponse(
        Long id,
        String role,     // USER / ASSISTANT
        String content,
        String status,   // DONE / ERROR / INTERRUPTED
        Instant createdAt
) {
}
