package com.familyos.integration.agent.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.integration.agent.dto.AgentLedgerLookupResponse;
import com.familyos.integration.agent.security.AgentActorResolver;
import com.familyos.ledger.dto.StatisticsResponse;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.service.AccountService;
import com.familyos.ledger.service.CategoryService;
import com.familyos.ledger.service.TransactionService;
import com.familyos.ledger.service.TransactionStatisticsService;
import com.familyos.person.service.FamilyService;
import com.familyos.person.service.PersonSettingService;
import com.familyos.schedule.dto.ScheduleResponse;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.schedule.service.ScheduleService;
import com.familyos.timeline.dto.TimelineResponse;
import com.familyos.timeline.service.TimelineService;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Hermes 내부 API — 행동 대행(C-4, architecture/24). 서비스 토큰으로 들어온 Hermes 호출에 대해
 * {@link AgentActorResolver}(X-Agent-Token)가 결정한 Person 으로 행동 주체를 정한 뒤 FamilyContext 를
 * 세팅하고 기존 도메인 서비스를 호출한다. family/visibility/거래규칙은 그대로 적용된다.
 *
 * <p>(C-4 §3.4, S4-H §2로 일부 갱신) 다른 도메인 서비스로의 호출 중 일부는 **레거시 시그니처를 그대로
 * 쓴다** — 이번 범위가 아니다: {@link #timeline} 의 3인자 {@code timelineService.timeline(date,from,to)} +
 * {@link #stripPhotos} 의 {@code TimelineItem} 9인자 보조 생성자, {@link #searchTransactions} 의
 * {@code transactionService.list(...)} 11인자, {@link #ledgerLookup} 의 {@code accountService.list()}·
 * {@code categoryService.list(null)}. {@link #statistics} 는 S4-H로 **5인자** 오버로드
 * {@code statisticsService.statistics(from,to,scope,basis,memberId)} 를 쓰도록 바뀌었다(앱과 같은
 * 기준) — basis 가 비어 있으면 {@link PersonSettingService#resolveStatsBasis} 로 채우고, {@code "ALL"}
 * 이면 레거시와 같은 결과가 되도록 basis·memberId 를 null 로 보낸다. 3인자 레거시 메서드 자체는
 * {@code TransactionStatisticsService}에 남아 있다(이 클래스가 더는 쓰지 않을 뿐).
 */
@Service
public class AgentApiService {

    private final AgentActorResolver actorResolver;
    private final TransactionService transactionService;
    private final TransactionStatisticsService statisticsService;
    private final TimelineService timelineService;
    private final ScheduleService scheduleService;
    private final AccountService accountService;
    private final CategoryService categoryService;
    private final PersonSettingService personSettingService;
    private final FamilyService familyService;

    public AgentApiService(AgentActorResolver actorResolver,
                           TransactionService transactionService,
                           TransactionStatisticsService statisticsService,
                           TimelineService timelineService,
                           ScheduleService scheduleService,
                           AccountService accountService,
                           CategoryService categoryService,
                           PersonSettingService personSettingService,
                           FamilyService familyService) {
        this.actorResolver = actorResolver;
        this.transactionService = transactionService;
        this.statisticsService = statisticsService;
        this.timelineService = timelineService;
        this.scheduleService = scheduleService;
        this.accountService = accountService;
        this.categoryService = categoryService;
        this.personSettingService = personSettingService;
        this.familyService = familyService;
    }

    /** Hermes 거래 등록. source 는 TELEGRAM 으로 강제. 매핑된 Person 으로 동작. */
    public TransactionResponse registerTransaction(TransactionRequest base) {
        TransactionRequest forced = withAgentSource(base);
        return actingAs(() -> transactionService.create(forced));
    }

    /**
     * Hermes 조회(통계). 매핑된 Person 권한 범위로 집계(S4-H, H2).
     *
     * <p>{@code basis} 가 비어 있으면 앱과 같은 기준({@link PersonSettingService#resolveStatsBasis} —
     * 저장값, 없으면 부모 ACCOUNT_OWNER·자녀 ACTOR)으로 5인자 호출한다. {@code "ALL"} 이면 "볼 수 있는
     * 거래 전부"(레거시 3인자와 같은 결과)가 되도록 basis·memberId 를 null 로 보낸다. 그 밖의 값은 그대로
     * 넘기고, {@code memberId} 검증(부모만·가족 구성원만)은 {@code TransactionStatisticsService} 의
     * 기존 {@code resolveSubject} 가 한다 — 여기서 새로 검증하지 않는다.
     */
    public StatisticsResponse statistics(@Nullable Instant from, @Nullable Instant to, @Nullable String scope,
                                         @Nullable String basis, @Nullable Long memberId) {
        return actingAs(() -> {
            if (basis == null || basis.isBlank()) {
                String resolved = personSettingService.resolveStatsBasis(FamilyContext.require().personId()).name();
                return statisticsService.statistics(from, to, scope, resolved, memberId);
            }
            if (basis.equalsIgnoreCase("ALL")) {
                return statisticsService.statistics(from, to, scope, null, null);
            }
            return statisticsService.statistics(from, to, scope, basis, memberId);
        });
    }

    /**
     * Hermes 조회(거래 검색, 개별 목록). memo 자유텍스트 부분일치(대소문자 무시).
     * 통계({@link #statistics})와 달리 개별 거래(날짜/금액/memo)를 그대로 반환한다.
     * 최대 20건(최신순) — 페이지네이션은 Hermes 사용성상 불필요하다고 판단, 생략.
     */
    public List<TransactionResponse> searchTransactions(String q, @Nullable Instant from,
                                                         @Nullable Instant to, @Nullable String scope) {
        return actingAs(() ->
                transactionService.list(from, to, null, null, null, scope, q, null, null, 0, 20).content());
    }

    /**
     * Hermes 조회(통합 타임라인). "오늘 타임라인" 등.
     *
     * <p>PHOTO 항목은 제외한다(F4) — 서명된 사진 URL(만료형 권한 URL)과 제목 없는 항목이 LLM
     * 대화·세션 기록에 남지 않게 한다. PHOTO 만 있던 날짜는 그 날짜째 응답에서 빠진다. 앱 자체의
     * {@code /timeline} 응답은 그대로다(이 경로만 후처리한다).
     */
    public TimelineResponse timeline(@Nullable LocalDate date, @Nullable LocalDate from, @Nullable LocalDate to) {
        TimelineResponse raw = actingAs(() -> timelineService.timeline(date, from, to));
        return excludePhotos(raw);
    }

    private TimelineResponse excludePhotos(TimelineResponse raw) {
        List<TimelineResponse.TimelineDay> days = raw.days().stream()
                .map(day -> new TimelineResponse.TimelineDay(
                        day.date(),
                        day.items().stream()
                                .filter(item -> !"PHOTO".equals(item.type()))
                                .map(this::stripPhotos)
                                .collect(Collectors.toList())))
                .filter(day -> !day.items().isEmpty())
                .collect(Collectors.toList());
        return new TimelineResponse(days);
    }

    /**
     * DIARY 항목의 서명된 사진 URL({@code photos})이 LLM(Hermes)으로 가지 않도록 제거한다(R-a §1.5).
     * {@code photoCount} 는 URL이 아니므로 그대로 둔다("사진 3장" 같은 문구에 쓸 수 있다).
     */
    private TimelineResponse.TimelineItem stripPhotos(TimelineResponse.TimelineItem item) {
        if (!"DIARY".equals(item.type())) {
            return item;
        }
        return new TimelineResponse.TimelineItem(
                item.type(), item.id(), item.time(), item.title(), item.amount(), item.thumbnailUrl(),
                item.takenAt(), item.photoCount(), null);
    }

    /** Hermes 조회(일정). "내일 일정?" 등. visibility 권한 범위 내. */
    public List<ScheduleResponse> schedules(@Nullable Instant from, @Nullable Instant to,
                                            @Nullable ScheduleType type, @Nullable String scope) {
        return actingAs(() -> scheduleService.list(from, to, type, scope, null));
    }

    /**
     * Hermes 조회(계좌·카테고리·구성원). 매핑된 Person 권한 범위(LedgerAccessPolicy)로 계좌 목록 +
     * usable 플래그. {@code members}(H3)는 "{배우자} 계좌에서 얼마" 같은 질문에서 이름→personId
     * 매핑에 쓴다(이메일 등 다른 정보는 담지 않는다).
     */
    public AgentLedgerLookupResponse ledgerLookup() {
        return actingAs(() -> {
            List<AgentLedgerLookupResponse.Member> members = familyService.getCurrentFamily().members().stream()
                    .map(m -> new AgentLedgerLookupResponse.Member(m.personId(), m.name(), m.role().name()))
                    .toList();
            return new AgentLedgerLookupResponse(accountService.list(), categoryService.list(null), members);
        });
    }

    // ---- 내부 ----

    /**
     * 행동 주체(Person/family/role)를 결정해 FamilyContext 를 세팅하고 action 실행.
     * 신원 결정 자체는 {@link AgentActorResolver}(X-Agent-Token) 가 담당.
     */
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

    private TransactionRequest withAgentSource(TransactionRequest b) {
        return new TransactionRequest(
                b.transactionType(), b.amount(), b.currency(),
                b.sourceAccountId(), b.targetAccountId(), b.categoryId(), b.subjectPersonId(),
                b.visibility(), b.occurredAt(), b.memo(), b.collectionId(),
                TransactionSource.TELEGRAM, b.tagIds(), b.visibleToGrantees());
    }
}
