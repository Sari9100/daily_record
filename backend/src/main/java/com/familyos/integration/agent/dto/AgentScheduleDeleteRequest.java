package com.familyos.integration.agent.dto;

/**
 * Hermes 일정 삭제 요청. 행동 주체는 {@code X-Agent-Token} 으로만 결정한다(architecture/23 §3.1,
 * C-4 §3.1 — 옛 telegramUserId 필드는 없앴다). 본문 자체에 더 실을 값이 없어 빈 객체를 받는다.
 */
public record AgentScheduleDeleteRequest() {
}
