package com.familyos.assistant.dto;

/** {@code GET /me/assistant/status} 응답 — 로그인한 사람의 에이전트 설정 존재 여부. */
public record AssistantStatusResponse(boolean isAvailable) {
}
