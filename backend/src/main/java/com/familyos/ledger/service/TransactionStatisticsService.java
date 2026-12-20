package com.familyos.ledger.service;

import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.AccountSpending;
import com.familyos.ledger.dto.ActorStat;
import com.familyos.ledger.dto.CategoryStat;
import com.familyos.ledger.dto.DayExpense;
import com.familyos.ledger.dto.MonthStat;
import com.familyos.ledger.dto.StatTotals;
import com.familyos.ledger.dto.StatisticsResponse;
import com.familyos.ledger.mapper.TransactionStatisticsMapper;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 가계부 통계(MyBatis). TRANSFER 제외, 거래 열람 조건은 {@code LedgerAccessFragments.txVisible}
 * 한 곳(S2, architecture/17)을 따른다. 월 그룹은 뷰어 timezone 의 로컬 월 기준(UTC→offset 변환).
 *
 * <p>[S4, architecture/27] {@code statistics(from,to,scope)} 3인자 메서드는 앱·에이전트 어디서도
 * 쓰지 않는 레거시 경로다(N-4c, architecture/47 — 테스트 {@code StatisticsBasisIntegrationTest}만
 * 사용) — 시그니처를 유지하고 내부에서 {@code basis=null, memberId=null}로 5인자 메서드에 위임한다
 * (Y1). 앱은 항상 5인자 오버로드로 basis 를 보낸다.
 */
@Service
@Transactional(readOnly = true)
public class TransactionStatisticsService {

    private final TransactionStatisticsMapper statisticsMapper;
    private final PersonRepository personRepository;
    private final LedgerAccessPolicy policy;

    public TransactionStatisticsService(TransactionStatisticsMapper statisticsMapper,
                                        PersonRepository personRepository,
                                        LedgerAccessPolicy policy) {
        this.statisticsMapper = statisticsMapper;
        this.personRepository = personRepository;
        this.policy = policy;
    }

    /** 레거시 경로(Y1) — 앱·에이전트 미사용, 테스트({@code StatisticsBasisIntegrationTest})만 쓴다. 건드리지 않는다. */
    public StatisticsResponse statistics(@Nullable Instant from, @Nullable Instant to, @Nullable String scope) {
        return statistics(from, to, scope, null, null);
    }

    public StatisticsResponse statistics(@Nullable Instant from, @Nullable Instant to, @Nullable String scope,
                                         @Nullable String basis, @Nullable Long memberId) {
        ViewerContext v = policy.viewer();
        String scopeVisibility = parseScope(scope);
        String zoneOffset = resolveZoneOffset(v.personId());
        String basisKey = parseBasis(basis);
        Long subjectId = basisKey == null ? v.personId() : resolveSubject(memberId, v);

        StatTotals totals = statisticsMapper.selectTotals(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                from, to, scopeVisibility, basisKey, subjectId);
        List<CategoryStat> byCategory = statisticsMapper.selectByCategory(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                from, to, scopeVisibility, basisKey, subjectId);
        List<MonthStat> byMonth = statisticsMapper.selectByMonth(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                from, to, scopeVisibility, zoneOffset, basisKey, subjectId);
        BigDecimal familyAccountSpending = statisticsMapper.selectFamilyAccountSpending(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                from, to, scopeVisibility);
        List<ActorStat> byActor = basisKey == null ? List.of() : statisticsMapper.selectByActor(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                from, to, scopeVisibility, basisKey, subjectId);

        BigDecimal ownSpending = basisKey == null ? null : totals.ownSpending();
        BigDecimal spentByOthers = basisKey == null ? null : totals.spentByOthers();

        return new StatisticsResponse(totals.totalIncome(), totals.totalExpense(), byCategory, byMonth,
                basisKey, ownSpending, spentByOthers, familyAccountSpending, byActor);
    }

    /**
     * [UX-4] 계좌별 이번 달 지출(W2) — 뷰어 timezone 기준 [월초, 다음 달 월초). month 형식이 틀리면 422.
     * 거래가 있는 계좌만 돌려준다(없으면 클라이언트가 0으로 본다).
     */
    public List<AccountSpending> spendingByAccount(@Nullable String month) {
        ViewerContext v = policy.viewer();
        ZoneId zone = resolveZone(v.personId());
        YearMonth ym = parseMonth(month, zone);
        Instant from = ym.atDay(1).atStartOfDay(zone).toInstant();
        Instant to = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
        return statisticsMapper.selectSpendingByAccount(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                from, to);
    }

    /**
     * [R-b V8] 날짜별 지출 — 범위는 최대 62일, 넘으면 422. baseFilter(열람+TRANSFER 제외+basis) 재사용,
     * basis 는 S4 의미 그대로(null/ACCOUNT_OWNER/ACTOR). memberId 선택은 이 엔드포인트에 없다(항상 나).
     */
    public List<DayExpense> expenseByDay(LocalDate from, LocalDate to, @Nullable String basis) {
        if (from.isAfter(to)) {
            throw new BusinessException("from 은 to 보다 클 수 없습니다.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > 62) {
            throw new BusinessException("최대 62일까지 조회할 수 있어요.");
        }
        ViewerContext v = policy.viewer();
        ZoneId zone = resolveZone(v.personId());
        String zoneOffset = resolveZoneOffset(v.personId());
        String basisKey = parseBasis(basis);
        Instant fromInstant = from.atStartOfDay(zone).toInstant();
        Instant toInstant = to.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);
        return statisticsMapper.selectExpenseByDay(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                fromInstant, toInstant, null, zoneOffset, basisKey, v.personId());
    }

    private YearMonth parseMonth(@Nullable String month, ZoneId zone) {
        if (month == null || month.isBlank()) {
            return YearMonth.now(zone);
        }
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new BusinessException("month 는 YYYY-MM 형식이어야 합니다.");
        }
    }

    private ZoneId resolveZone(Long personId) {
        Person person = personRepository.findById(personId)
                .orElseThrow(() -> NotFoundException.of("사용자", personId));
        return ZoneId.of(person.getTimezone());
    }

    /** basis 검증(architecture/27 §3.1). null/빈 값 → 레거시(null 반환). */
    private @Nullable String parseBasis(@Nullable String basis) {
        if (basis == null || basis.isBlank()) {
            return null;
        }
        String key = basis.toUpperCase();
        if (!key.equals("ACCOUNT_OWNER") && !key.equals("ACTOR")) {
            throw new BusinessException("basis 는 ACCOUNT_OWNER/ACTOR 만 허용됩니다.");
        }
        return key;
    }

    /**
     * 대상자 resolve(Y5) — memberId 가 없거나 나 자신이면 나. 그 외는 목록 {@code view=MEMBER}와 같은
     * 검증(부모만, 가족 구성원만)·같은 메시지를 쓴다({@code TransactionService.parseView} 참조).
     */
    private Long resolveSubject(@Nullable Long memberId, ViewerContext v) {
        if (memberId == null || memberId.equals(v.personId())) {
            return v.personId();
        }
        if (!v.isParent()) {
            throw new BusinessException("구성원별 보기는 부모만 쓸 수 있어요.");
        }
        if (!(v.isParentPerson(memberId) || v.isChildPerson(memberId))) {
            throw new BusinessException("가족 구성원을 선택해 주세요.");
        }
        return memberId;
    }

    /** scope(보기 필터) → visibility 문자열(매퍼용). ALL/null → null. */
    private @Nullable String parseScope(@Nullable String scope) {
        if (scope == null || scope.isBlank() || scope.equalsIgnoreCase("ALL")) {
            return null;
        }
        return switch (scope.toUpperCase()) {
            case "PRIVATE" -> "PRIVATE";
            case "PARENTS" -> "PARENTS";
            default -> throw new BusinessException("scope 는 ALL/PRIVATE/PARENTS 만 허용됩니다.");
        };
    }

    /** 뷰어 timezone 의 현재 offset("+09:00" 등). MySQL CONVERT_TZ 용 — UTC 는 "Z" 대신 "+00:00". */
    private String resolveZoneOffset(Long personId) {
        Person person = personRepository.findById(personId)
                .orElseThrow(() -> NotFoundException.of("사용자", personId));
        ZoneId zone = ZoneId.of(person.getTimezone());
        ZoneOffset offset = zone.getRules().getOffset(Instant.now());
        String id = offset.getId();
        return "Z".equals(id) ? "+00:00" : id;
    }
}
