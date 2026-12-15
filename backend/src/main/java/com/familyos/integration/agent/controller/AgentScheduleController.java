package com.familyos.integration.agent.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.integration.agent.dto.AgentScheduleDeleteRequest;
import com.familyos.integration.agent.dto.AgentScheduleRequest;
import com.familyos.integration.agent.service.AgentScheduleService;
import com.familyos.schedule.dto.ScheduleResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hermes 내부 API — 일정 <b>쓰기</b>(생성/수정/삭제). 서비스 토큰 인증({@code HermesServiceTokenFilter}).
 *
 * <p>조회(GET {@code /schedules})는 {@code AgentApiController} 에 있다. 여기서는 쓰기만 담당하며
 * 같은 base path 를 공유하되 HTTP 메서드가 달라 매핑이 충돌하지 않는다. 행동 주체는
 * {@code X-Agent-Token} 으로만 결정된다(C-4 §3.1).
 */
@RestController
@RequestMapping("/api/v1/integrations/agent")
public class AgentScheduleController {

    private final AgentScheduleService agentScheduleService;

    public AgentScheduleController(AgentScheduleService agentScheduleService) {
        this.agentScheduleService = agentScheduleService;
    }

    @PostMapping("/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ScheduleResponse> create(@Valid @RequestBody AgentScheduleRequest request) {
        return ApiResponse.ok(agentScheduleService.create(request.schedule()));
    }

    @PutMapping("/schedules/{id}")
    public ApiResponse<ScheduleResponse> update(@PathVariable Long id,
                                                @Valid @RequestBody AgentScheduleRequest request) {
        return ApiResponse.ok(agentScheduleService.update(id, request.schedule()));
    }

    @DeleteMapping("/schedules/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    @Valid @RequestBody AgentScheduleDeleteRequest request) {
        agentScheduleService.delete(id);
        return ApiResponse.ok();
    }
}
