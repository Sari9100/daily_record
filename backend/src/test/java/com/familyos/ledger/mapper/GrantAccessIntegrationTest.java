package com.familyos.ledger.mapper;

import com.familyos.collection.dto.CollectionSummaryResponse;
import com.familyos.collection.entity.Collection;
import com.familyos.collection.mapper.CollectionSummaryMapper;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.ledger.dto.StatTotals;
import com.familyos.ledger.dto.TransactionRow;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.mapper.TransactionStatisticsMapper;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.support.AbstractIntegrationTest;
import com.familyos.timeline.dto.TimelineRow;
import com.familyos.timeline.mapper.TimelineMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * architecture/25 §3.4·§6-3: R4(can_view_all) 전체 열람·마스킹 행을 실 MySQL로 검증한다.
 * P1(소유자, 부모) · P2(grantee, 부모) · C(자녀, grant 없음). P1 소유 계좌 a1 를 P2 에게 공유한다.
 */
@Transactional
// webEnvironment=MOCK(부모 AbstractIntegrationTest 는 NONE) — HttpServletRequest 빈을 mock 으로
// 등록해, webEnvironment=NONE 에서는 와이어링이 안 되는 TelegramActorResolver(통합 애플리케이션
// 컨텍스트에 늘 포함됨, architecture/24 C-4 전까지 integration/telegram 은 이번 스펙 수정 금지)의
// 생성자 의존성을 해소한다. S3 코드 자체와는 무관한 선행 결함 — 이 테스트 클래스에만 국한해 우회.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class GrantAccessIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired com.familyos.person.repository.PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired TransactionQueryMapper queryMapper;
    @Autowired TransactionStatisticsMapper statisticsMapper;
    @Autowired TimelineMapper timelineMapper;
    @Autowired CollectionRepository collectionRepository;
    @Autowired CollectionSummaryMapper collectionSummaryMapper;

    private Long familyId;
    private Long p1;
    private Long p2;
    private Long c;
    private Long a1; // P1 소유, P2 에게 공유

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("S3가족")).getId();
        p1 = personRepository.saveAndFlush(new Person("부모1", null, null)).getId();
        p2 = personRepository.saveAndFlush(new Person("부모2", null, null)).getId();
        c = personRepository.saveAndFlush(new Person("자녀", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p1).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p2).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(c).orElseThrow(), FamilyRole.CHILD, Instant.now()));

        a1 = accountRepository.saveAndFlush(
                new Account(familyId, "P1개인", AssetType.BANK, AccountOwnerType.PERSON, p1, Visibility.PRIVATE)).getId();
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Long savePrivateExpense(Long createdBy, BigDecimal amount, boolean visibleToGrantees) {
        FamilyContext.set(new AuthUser(createdBy, 1L, familyId, FamilyRole.PARENT));
        return transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                amount, "KRW", a1, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), "메모", null,
                TransactionSource.MANUAL, visibleToGrantees)).getId();
    }

    private TransactionRow findRow(Long txId, Long viewerId, boolean isParent, Set<Long> viewAll) {
        return queryMapper.findVisibleRow(familyId, viewerId, isParent, Set.of(p1, p2), Set.of(c), viewAll, txId);
    }

    @Test
    void can_view_all_없으면_본인_거래만_보인다() {
        Long tx = savePrivateExpense(p1, new BigDecimal("1000"), false);

        // P2 는 grant 자체가 없음(viewAllAccountIds 비어 있음) → 행 자체가 없음
        assertThat(findRow(tx, p2, true, Set.of())).isNull();
    }

    @Test
    void can_view_all_있으면_visible_to_grantees_꺼진_PRIVATE은_마스킹_행이다() {
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, p2, false, true, null));
        Long tx = savePrivateExpense(p1, new BigDecimal("1000"), false);

        TransactionRow row = findRow(tx, p2, true, Set.of(a1));

        assertThat(row).isNotNull();
        assertThat(row.masked()).isTrue();
    }

    @Test
    void visible_to_grantees_켜면_전체_열람된다() {
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, p2, false, true, null));
        Long tx = savePrivateExpense(p1, new BigDecimal("1000"), true);

        TransactionRow row = findRow(tx, p2, true, Set.of(a1));

        assertThat(row).isNotNull();
        assertThat(row.masked()).isFalse();
    }

    /**
     * architecture/25 §3.4: R4/마스킹은 "작성자가 부모"인 거래에만 열린다(grant는 부모 소유 계좌에만
     * 만들 수 있으므로, 공유 계좌라도 자녀가 쓴 거래는 다른 공유받은 사람에게 전혀 보이지 않아야 한다
     * — 같은 공유 계좌를 쓰는 형제의 비공개를 지키는 조건). 자녀 c 가 can_spend 로 a1 에서 지출,
     * p2 는 a1 의 can_view_all grantee — created_by=c 가 parentIds 밖이라 행 자체가 없어야 한다.
     * (openChildIds 는 비워 R3 자동열람이 섞이지 않게 한다 — R3 은 이 테스트의 관심사가 아님)
     */
    @Test
    void 공유계좌를_쓴_자녀의_PRIVATE은_다른_공유자에게_행자체가_없다() {
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, c, true, false, null));  // 자녀: 지출만
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, p2, false, true, null)); // p2: 전체보기

        FamilyContext.set(new AuthUser(c, 1L, familyId, FamilyRole.CHILD));
        Long tx = transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                new BigDecimal("1000"), "KRW", a1, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, null,
                TransactionSource.MANUAL, false)).getId();

        TransactionRow row = queryMapper.findVisibleRow(familyId, p2, true, Set.of(p1, p2), Set.of(), Set.of(a1), tx);

        assertThat(row).isNull();
    }

    @Test
    void 목록에서_q필터가_있으면_마스킹_행이_제외된다() {
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, p2, false, true, null));
        savePrivateExpense(p1, new BigDecimal("1000"), false); // 마스킹 대상

        List<TransactionRow> withoutFilter = queryMapper.searchRows(familyId, p2, true, Set.of(p1, p2), Set.of(c), Set.of(a1),
                null, null, null, null, null, null, "커피", null, null, 0, 50);
        List<TransactionRow> withQFilter = queryMapper.searchRows(familyId, p2, true, Set.of(p1, p2), Set.of(c), Set.of(a1),
                null, null, null, null, null, null, "메모", null, null, 0, 50);

        assertThat(withoutFilter).isEmpty(); // q="커피" 는 매칭 없음(마스킹 행도 아예 제외됐으므로 빈 결과)
        assertThat(withQFilter).isEmpty(); // q 가 있으면 마스킹 행은 제외 — 보이는 행도 없으므로 빈 결과
    }

    @Test
    void 목록에서_필터없으면_마스킹_행이_포함된다() {
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, p2, false, true, null));
        Long tx = savePrivateExpense(p1, new BigDecimal("1000"), false);

        List<TransactionRow> rows = queryMapper.searchRows(familyId, p2, true, Set.of(p1, p2), Set.of(c), Set.of(a1),
                null, null, null, null, null, null, null, null, null, 0, 50);

        assertThat(rows).anySatisfy(r -> {
            assertThat(r.id()).isEqualTo(tx);
            assertThat(r.masked()).isTrue();
        });
    }

    @Test
    void 통계_타임라인_묶음요약에는_마스킹_행이_없다() {
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, p2, false, true, null));
        Long collectionId = collectionRepository.saveAndFlush(new Collection(familyId, "묶음", null, null, null)).getId();
        FamilyContext.set(new AuthUser(p1, 1L, familyId, FamilyRole.PARENT));
        transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                new BigDecimal("9000"), "KRW", a1, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, collectionId,
                TransactionSource.MANUAL, false)); // 마스킹 대상(visible_to_grantees=0)

        StatTotals totals = statisticsMapper.selectTotals(familyId, p2, true, Set.of(p1, p2), Set.of(c), Set.of(a1),
                null, null, null, null, p2);
        CollectionSummaryResponse summary = collectionSummaryMapper.selectSummary(
                familyId, collectionId, p2, true, Set.of(p1, p2), Set.of(c), Set.of(a1));
        List<TimelineRow> timeline = timelineMapper.timeline(familyId, p2, true, Set.of(p1, p2), Set.of(c), Set.of(a1),
                LocalDate.now().minusDays(1), LocalDate.now().plusDays(1), "+09:00", null);

        assertThat(totals.totalExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.totalExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(timeline.stream().filter(r -> "TRANSACTION".equals(r.type()))).isEmpty();
    }
}
