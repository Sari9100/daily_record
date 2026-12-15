package com.familyos.integration.telegram.dto;

import com.familyos.schedule.dto.ScheduleRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Hermes 일정 생성/수정 요청. 행동 주체는 {@code X-Agent-Token}(있으면 우선) 또는 telegramUserId 로 결정
 * (architecture/23 §3.1), 일정 본문은 기존 {@link ScheduleRequest} 를 그대로 재사용한다.
 */
public record TelegramScheduleRequest(
        @Nullable Long telegramUserId,
        @NotNull @Valid ScheduleRequest schedule
) {
}
