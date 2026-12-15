package com.familyos.integration.agent.dto;

import com.familyos.schedule.dto.ScheduleRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Hermes 일정 생성/수정 요청. 행동 주체는 {@code X-Agent-Token} 으로만 결정한다(architecture/23 §3.1,
 * C-4 §3.1), 일정 본문은 기존 {@link ScheduleRequest} 를 그대로 재사용한다.
 */
public record AgentScheduleRequest(
        @NotNull @Valid ScheduleRequest schedule
) {
}
