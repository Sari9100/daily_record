package com.familyos.integration.agent.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.integration.agent.security.AgentActorResolver;
import com.familyos.schedule.dto.ScheduleRequest;
import com.familyos.schedule.dto.ScheduleResponse;
import com.familyos.schedule.service.ScheduleService;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

/**
 * Hermes(에이전트) 일정 쓰기 대행. {@link AgentApiService#registerTransaction} 의 actingAs 패턴을 따라
 * 행동 주체({@link AgentActorResolver})로 {@link FamilyContext} 를 세팅한 뒤 기존 {@link ScheduleService} 를 호출한다.
 *
 * <p>family 격리 · visibility(작성자/마스킹) · subject/participant·collection alive · 시각/날짜 이원화 검증은
 * 모두 {@link ScheduleService} 가 그대로 적용한다(별도 우회 없음).
 */
@Service
public class AgentScheduleService {

    private final AgentActorResolver actorResolver;
    private final ScheduleService scheduleService;

    public AgentScheduleService(AgentActorResolver actorResolver, ScheduleService scheduleService) {
        this.actorResolver = actorResolver;
        this.scheduleService = scheduleService;
    }

    /** Hermes 일정 등록. 매핑된 Person 으로 동작. */
    public ScheduleResponse create(ScheduleRequest req) {
        return actingAs(() -> scheduleService.create(req));
    }

    /** Hermes 일정 수정. 작성자 본인만(위반 404 — ScheduleService 가 판정). */
    public ScheduleResponse update(Long id, ScheduleRequest req) {
        return actingAs(() -> scheduleService.update(id, req));
    }

    /** Hermes 일정 삭제(soft). 작성자 본인만. */
    public void delete(Long id) {
        actingAs(() -> {
            scheduleService.delete(id);
            return null;
        });
    }

    // ---- 내부 ----

    private <T> T actingAs(Supplier<T> action) {
        AuthUser actor = actorResolver.resolve();
        AuthUser previous = FamilyContext.getOrNull();
        FamilyContext.set(actor);
        try {
            return action.get();
        } finally {
            if (previous != null) {
                FamilyContext.set(previous);
            } else {
                FamilyContext.clear();
            }
        }
    }
}
