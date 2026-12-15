package com.familyos.integration.telegram.dto;

import org.jspecify.annotations.Nullable;

/**
 * Hermes 일정 삭제 요청. 행동 주체는 {@code X-Agent-Token}(있으면 우선) 또는 telegramUserId 로 결정(architecture/23 §3.1).
 */
public record TelegramScheduleDeleteRequest(
        @Nullable Long telegramUserId
) {
}
