package com.familyos.integration.agent.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.integration.agent.security.AgentActorResolver;
import com.familyos.schedule.dto.ScheduleRequest;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.schedule.service.ScheduleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AgentScheduleService: Hermes(에이전트) 일정 쓰기 대행.
 *
 * <p>행동 주체 결정 자체(X-Agent-Token·401)는 {@code AgentActorResolver}
 * (단위: {@link com.familyos.integration.agent.security.AgentActorResolverTest}) 가 책임지므로
 * 여기서는 mock 해 둔다. 이 클래스는 그 결과로 FamilyContext 를 세팅하고 ScheduleService 에
 * 위임·정리하는 부분만 검증한다. 일정 규칙(이원화·subject/collection alive 422·visibility 404)은
 * {@link ScheduleService} 가 적용하며 {@code ScheduleServiceTest} 가 별도로 검증한다.
 */
@ExtendWith(MockitoExtension.class)
class AgentScheduleServiceTest {

    private static final Long PERSON_ID = 5L;
    private static final Long FAMILY_ID = 1L;
    private static final Long SCHEDULE_ID = 42L;
    private static final AuthUser ACTOR = new AuthUser(PERSON_ID, null, FAMILY_ID, FamilyRole.PARENT);

    @Mock AgentActorResolver actorResolver;
    @Mock ScheduleService scheduleService;

    AgentScheduleService service;

    @BeforeEach
    void setUp() {
        service = new AgentScheduleService(actorResolver, scheduleService);
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private ScheduleRequest timedEvent() {
        return new ScheduleRequest("회의", null, null,
                Instant.parse("2026-06-21T01:00:00Z"), null, null, null, false,
                Visibility.PRIVATE, ScheduleType.EVENT, null, null, null, null);
    }

    @Test
    void create_resolver가_결정한_Person으로_대행하고_컨텍스트를_정리한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        AtomicReference<AuthUser> ctxDuring = new AtomicReference<>();
        when(scheduleService.create(any())).thenAnswer(inv -> {
            ctxDuring.set(FamilyContext.getOrNull());
            return null;
        });

        service.create(timedEvent());

        assertThat(ctxDuring.get()).isNotNull();
        assertThat(ctxDuring.get().personId()).isEqualTo(PERSON_ID);
        assertThat(ctxDuring.get().familyId()).isEqualTo(FAMILY_ID);
        assertThat(ctxDuring.get().role()).isEqualTo(FamilyRole.PARENT);
        verify(scheduleService).create(any());
        assertThat(FamilyContext.getOrNull()).isNull(); // 대행 후 정리
    }

    @Test
    void update_resolver가_결정한_Person으로_대행하고_id와_요청을_그대로_위임한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        AtomicReference<AuthUser> ctxDuring = new AtomicReference<>();
        when(scheduleService.update(anyLong(), any())).thenAnswer(inv -> {
            ctxDuring.set(FamilyContext.getOrNull());
            return null;
        });

        service.update(SCHEDULE_ID, timedEvent());

        assertThat(ctxDuring.get()).isNotNull();
        assertThat(ctxDuring.get().personId()).isEqualTo(PERSON_ID);
        verify(scheduleService).update(org.mockito.ArgumentMatchers.eq(SCHEDULE_ID), any());
        assertThat(FamilyContext.getOrNull()).isNull();
    }

    @Test
    void delete_resolver가_결정한_Person으로_대행하고_scheduleService_delete를_호출한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        AtomicReference<AuthUser> ctxDuring = new AtomicReference<>();
        doAnswer(inv -> {
            ctxDuring.set(FamilyContext.getOrNull());
            return null;
        }).when(scheduleService).delete(SCHEDULE_ID);

        service.delete(SCHEDULE_ID);

        assertThat(ctxDuring.get()).isNotNull();
        assertThat(ctxDuring.get().familyId()).isEqualTo(FAMILY_ID);
        verify(scheduleService).delete(SCHEDULE_ID);
        assertThat(FamilyContext.getOrNull()).isNull();
    }

    @Test
    void resolver가_401을_던지면_위임하지_않는다() {
        when(actorResolver.resolve()).thenThrow(
                new com.familyos.common.error.BusinessException(com.familyos.common.error.ErrorCode.UNAUTHENTICATED, "유효한 에이전트 토큰이 필요합니다."));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(timedEvent()))
                .isInstanceOf(com.familyos.common.error.BusinessException.class);
        org.mockito.Mockito.verify(scheduleService, org.mockito.Mockito.never()).create(any());
    }

    @Test
    void 대행_전_컨텍스트는_대행_후_복원된다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        AuthUser previous = new AuthUser(100L, 200L, 9L, FamilyRole.PARENT);
        FamilyContext.set(previous);
        when(scheduleService.create(any())).thenReturn(null);

        service.create(timedEvent());

        assertThat(FamilyContext.getOrNull()).isSameAs(previous);
    }
}
