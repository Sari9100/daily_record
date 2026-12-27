package com.familyos.integration.agent.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.integration.agent.dto.AgentLedgerLookupResponse;
import com.familyos.integration.agent.security.AgentActorResolver;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.CategoryResponse;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.service.AccountService;
import com.familyos.ledger.service.CategoryService;
import com.familyos.ledger.service.TransactionService;
import com.familyos.ledger.service.TransactionStatisticsService;
import com.familyos.person.dto.FamilyOverviewResponse;
import com.familyos.person.entity.StatsBasis;
import com.familyos.person.service.FamilyService;
import com.familyos.person.service.PersonSettingService;
import com.familyos.timeline.dto.TimelineResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AgentApiService: 행동 대행(resolver 가 결정한 Person 으로 FamilyContext 세팅) + source=TELEGRAM 강제.
 *
 * <p>행동 주체 결정 자체(X-Agent-Token·401)는 {@code AgentActorResolver}
 * (단위: {@link com.familyos.integration.agent.security.AgentActorResolverTest}) 책임이라
 * 여기서는 mock 해 둔다. (C-4) 연결(link/unlink)은 없앴다 — 더 이상 테스트하지 않는다.
 */
@ExtendWith(MockitoExtension.class)
class AgentApiServiceTest {

    private static final Long PERSON_ID = 5L;
    private static final Long FAMILY_ID = 1L;
    private static final AuthUser ACTOR = new AuthUser(PERSON_ID, null, FAMILY_ID, FamilyRole.PARENT);

    @Mock AgentActorResolver actorResolver;
    @Mock TransactionService transactionService;
    @Mock TransactionStatisticsService statisticsService;
    @Mock com.familyos.timeline.service.TimelineService timelineService;
    @Mock com.familyos.schedule.service.ScheduleService scheduleService;
    @Mock AccountService accountService;
    @Mock CategoryService categoryService;
    @Mock PersonSettingService personSettingService;
    @Mock FamilyService familyService;

    AgentApiService service;

    @BeforeEach
    void setUp() {
        service = new AgentApiService(actorResolver,
                transactionService, statisticsService, timelineService, scheduleService,
                accountService, categoryService, personSettingService, familyService);
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private TransactionRequest baseExpense() {
        return new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("5000"), "KRW",
                1L, null, null, null, Visibility.PRIVATE, Instant.parse("2026-06-19T02:30:00Z"),
                "스타벅스", null, TransactionSource.MANUAL, null);
    }

    /** baseExpense()와 동일하되 visibleToGrantees(14번째 필드)만 캐노니컬 생성자로 명시한다(P0-3, H7). */
    private TransactionRequest baseExpenseVisibleToGrantees(boolean visibleToGrantees) {
        TransactionRequest base = baseExpense();
        return new TransactionRequest(base.transactionType(), base.amount(), base.currency(),
                base.sourceAccountId(), base.targetAccountId(), base.categoryId(), base.subjectPersonId(),
                base.visibility(), base.occurredAt(), base.memo(), base.collectionId(),
                base.source(), base.tagIds(), visibleToGrantees);
    }

    @Test
    void 거래등록시_resolver가_결정한_Person으로_대행하고_source는_TELEGRAM으로_강제한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);

        // create 호출 시점의 FamilyContext 를 포착
        AtomicReference<AuthUser> ctxDuring = new AtomicReference<>();
        when(transactionService.create(any())).thenAnswer(inv -> {
            ctxDuring.set(FamilyContext.getOrNull());
            return null;
        });

        service.registerTransaction(baseExpense());

        // 대행 주체 = resolver 가 결정한 Person/family
        assertThat(ctxDuring.get()).isNotNull();
        assertThat(ctxDuring.get().personId()).isEqualTo(PERSON_ID);
        assertThat(ctxDuring.get().familyId()).isEqualTo(FAMILY_ID);
        // source 강제 TELEGRAM
        ArgumentCaptor<TransactionRequest> captor = ArgumentCaptor.forClass(TransactionRequest.class);
        verify(transactionService).create(captor.capture());
        assertThat(captor.getValue().source()).isEqualTo(TransactionSource.TELEGRAM);
        // visibleToGrantees 미지정 입력은 여전히 false(P0-3 회귀 확인) — 필드 자체는 null(미지정)이라
        // null-safe 접근자(visibleToGranteesOrDefault)로 확인한다
        assertThat(captor.getValue().visibleToGranteesOrDefault()).isFalse();
        // 호출 후 컨텍스트 정리
        assertThat(FamilyContext.getOrNull()).isNull();
    }

    @Test
    void 거래등록시_visibleToGrantees가_true인_요청은_transactionService_create까지_그대로_전달된다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);

        service.registerTransaction(baseExpenseVisibleToGrantees(true));

        ArgumentCaptor<TransactionRequest> captor = ArgumentCaptor.forClass(TransactionRequest.class);
        verify(transactionService).create(captor.capture());
        assertThat(captor.getValue().visibleToGrantees()).isTrue();
        // source 강제는 이 경로에서도 그대로 적용됨(변경 없음)
        assertThat(captor.getValue().source()).isEqualTo(TransactionSource.TELEGRAM);
    }

    @Test
    void resolver가_401을_던지면_그대로_전파된다() {
        when(actorResolver.resolve()).thenThrow(new BusinessException(ErrorCode.UNAUTHENTICATED, "유효한 에이전트 토큰이 필요합니다."));
        assertThatThrownBy(() -> service.registerTransaction(baseExpense()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void ledgerLookup은_resolver가_결정한_Person으로_accountService와_categoryService를_호출한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);

        List<AccountResponse> accounts = List.of();
        List<CategoryResponse> categories = List.of();
        AtomicReference<AuthUser> ctxDuring = new AtomicReference<>();
        when(accountService.list()).thenAnswer(inv -> {
            ctxDuring.set(FamilyContext.getOrNull());
            return accounts;
        });
        when(categoryService.list(null)).thenReturn(categories);
        when(familyService.getCurrentFamily()).thenReturn(
                new FamilyOverviewResponse(new FamilyOverviewResponse.FamilyDto(FAMILY_ID, "우리집"), List.of()));

        AgentLedgerLookupResponse res = service.ledgerLookup();

        assertThat(res.accounts()).isSameAs(accounts);
        assertThat(res.categories()).isSameAs(categories);
        assertThat(ctxDuring.get()).isNotNull();
        assertThat(ctxDuring.get().personId()).isEqualTo(PERSON_ID);
        assertThat(ctxDuring.get().familyId()).isEqualTo(FAMILY_ID);
        verify(accountService).list();
        verify(categoryService).list(null);
        assertThat(FamilyContext.getOrNull()).isNull();
    }

    // ---- 구성원 조회(S4-H, H3) ----

    @Test
    void ledgerLookup은_가족_구성원을_personId_name_role만_담아_돌려준다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        when(accountService.list()).thenReturn(List.of());
        when(categoryService.list(null)).thenReturn(List.of());
        when(familyService.getCurrentFamily()).thenReturn(new FamilyOverviewResponse(
                new FamilyOverviewResponse.FamilyDto(FAMILY_ID, "우리집"),
                List.of(
                        new FamilyOverviewResponse.MemberDto(PERSON_ID, "사용자", FamilyRole.PARENT, true, null, null, null),
                        new FamilyOverviewResponse.MemberDto(9L, "배우자", FamilyRole.PARENT, true, null, null, null))));

        AgentLedgerLookupResponse res = service.ledgerLookup();

        assertThat(res.members()).containsExactly(
                new AgentLedgerLookupResponse.Member(PERSON_ID, "사용자", "PARENT"),
                new AgentLedgerLookupResponse.Member(9L, "배우자", "PARENT"));
    }

    // ---- 타임라인 PHOTO 제외(F4, 1.5) ----

    @Test
    void timeline은_PHOTO_항목을_빼고_같은_날의_다른_항목은_남긴다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);

        LocalDate date = LocalDate.of(2026, 6, 19);
        TimelineResponse.TimelineItem photoItem = new TimelineResponse.TimelineItem(
                "PHOTO", 1L, "09:00", null, null, "/api/v1/photos/1/raw?exp=1&sig=a",
                Instant.parse("2026-06-19T00:00:00Z"), null, null);
        TimelineResponse.TimelineItem diaryItem = new TimelineResponse.TimelineItem(
                "DIARY", 2L, "10:00", "오늘 기록", null, null, null, null, null);
        TimelineResponse raw = new TimelineResponse(
                List.of(new TimelineResponse.TimelineDay(date, List.of(photoItem, diaryItem))));
        when(timelineService.timeline(date, null, null)).thenReturn(raw);

        TimelineResponse result = service.timeline(date, null, null);

        assertThat(result.days()).hasSize(1);
        assertThat(result.days().get(0).date()).isEqualTo(date);
        assertThat(result.days().get(0).items()).containsExactly(diaryItem);
    }

    @Test
    void timeline에서_PHOTO만_있던_날은_날짜째_빠진다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);

        LocalDate photoOnlyDay = LocalDate.of(2026, 6, 19);
        LocalDate mixedDay = LocalDate.of(2026, 6, 20);
        TimelineResponse.TimelineItem photoItem = new TimelineResponse.TimelineItem(
                "PHOTO", 1L, "09:00", null, null, "/api/v1/photos/1/raw?exp=1&sig=a",
                Instant.parse("2026-06-19T00:00:00Z"), null, null);
        TimelineResponse.TimelineItem scheduleItem = new TimelineResponse.TimelineItem(
                "SCHEDULE", 3L, "11:00", "병원", null, null, null, null, null);
        TimelineResponse raw = new TimelineResponse(List.of(
                new TimelineResponse.TimelineDay(photoOnlyDay, List.of(photoItem)),
                new TimelineResponse.TimelineDay(mixedDay, List.of(photoItem, scheduleItem))));
        when(timelineService.timeline(null, photoOnlyDay, mixedDay)).thenReturn(raw);

        TimelineResponse result = service.timeline(null, photoOnlyDay, mixedDay);

        assertThat(result.days()).hasSize(1);
        assertThat(result.days().get(0).date()).isEqualTo(mixedDay);
        assertThat(result.days().get(0).items()).containsExactly(scheduleItem);
    }

    @Test
    void timeline은_DIARY_항목의_photos를_null로_지우고_photoCount는_유지한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);

        LocalDate date = LocalDate.of(2026, 6, 19);
        List<TimelineResponse.PhotoThumb> photoThumbs = List.of(
                new TimelineResponse.PhotoThumb(1L, "/api/v1/photos/1/raw?exp=1&sig=a",
                        Instant.parse("2026-06-19T00:00:00Z")));
        TimelineResponse.TimelineItem diaryItem = new TimelineResponse.TimelineItem(
                "DIARY", 2L, "10:00", "오늘 기록", null, null, null, 3, photoThumbs);
        TimelineResponse raw = new TimelineResponse(
                List.of(new TimelineResponse.TimelineDay(date, List.of(diaryItem))));
        when(timelineService.timeline(date, null, null)).thenReturn(raw);

        TimelineResponse result = service.timeline(date, null, null);

        assertThat(result.days()).hasSize(1);
        TimelineResponse.TimelineItem resultItem = result.days().get(0).items().get(0);
        assertThat(resultItem.type()).isEqualTo("DIARY");
        assertThat(resultItem.id()).isEqualTo(2L);
        assertThat(resultItem.photos()).isNull();
        assertThat(resultItem.photoCount()).isEqualTo(3);
    }

    // ---- 통계 기준(S4-H, H1·H2) — §5 자가 확인 ①②③ ----

    @Test
    void basis_없으면_resolveStatsBasis_값으로_5인자_호출한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        when(personSettingService.resolveStatsBasis(PERSON_ID)).thenReturn(StatsBasis.ACCOUNT_OWNER);
        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-06-30T23:59:59Z");

        service.statistics(from, to, "ALL", null, null);

        verify(personSettingService).resolveStatsBasis(PERSON_ID);
        verify(statisticsService).statistics(from, to, "ALL", "ACCOUNT_OWNER", null);
    }

    @Test
    void basis가_ALL이면_레거시와_같은_null_null로_5인자_호출한다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-06-30T23:59:59Z");

        service.statistics(from, to, "ALL", "ALL", 9L);

        verify(statisticsService).statistics(from, to, "ALL", null, null);
        verify(personSettingService, org.mockito.Mockito.never()).resolveStatsBasis(any());
    }

    @Test
    void basis와_memberId가_있으면_그대로_넘긴다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-06-30T23:59:59Z");

        service.statistics(from, to, "ALL", "ACTOR", 9L);

        verify(statisticsService).statistics(from, to, "ALL", "ACTOR", 9L);
        verify(personSettingService, org.mockito.Mockito.never()).resolveStatsBasis(any());
    }

    // ---- (C-4 §3.4) 레거시 시그니처 유지 — 다른 도메인 서비스로의 11인자 호출 확인 ----

    @Test
    void searchTransactions는_transactionService의_11인자_레거시_list를_그대로_부른다() {
        when(actorResolver.resolve()).thenReturn(ACTOR);
        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-06-30T23:59:59Z");
        when(transactionService.list(from, to, null, null, null, "ALL", "스타벅스", null, null, 0, 20))
                .thenReturn(new com.familyos.common.web.PageResponse<>(List.of(), 0, 20, 0, 0));

        service.searchTransactions("스타벅스", from, to, "ALL");

        verify(transactionService).list(from, to, null, null, null, "ALL", "스타벅스", null, null, 0, 20);
    }
}
