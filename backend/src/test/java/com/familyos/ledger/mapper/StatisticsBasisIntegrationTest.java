package com.familyos.ledger.mapper;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.web.PageResponse;
import com.familyos.ledger.dto.AccountSpending;
import com.familyos.ledger.dto.ActorStat;
import com.familyos.ledger.dto.StatisticsResponse;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.ledger.service.TransactionService;
import com.familyos.ledger.service.TransactionStatisticsService;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.entity.StatsBasis;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.person.service.PersonSettingService;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/27 §6: 통계 기준(basis)·누가 썼나·가족 공용 줄을 실 MySQL로 검증한다.
 * A·B(부모) · C(자녀). {@code GrantAccessIntegrationTest}의 픽스처 방식을 따른다.
 */
@Transactional
// webEnvironment=MOCK — GrantAccessIntegrationTest 와 같은 이유(TelegramActorResolver 선행 결함 우회).
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class StatisticsBasisIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired PersonSettingRepository settingRepository;
    @Autowired TransactionStatisticsService statisticsService;
    @Autowired TransactionService transactionService;
    @Autowired PersonSettingService personSettingService;

    private Long familyId;
    private Long a; // 부모A
    private Long b; // 부모B
    private Long c; // 자녀

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("S4가족")).getId();
        a = personRepository.saveAndFlush(new Person("부모A", null, null)).getId();
        b = personRepository.saveAndFlush(new Person("부모B", null, null)).getId();
        c = personRepository.saveAndFlush(new Person("자녀C", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(a).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(b).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(c).orElseThrow(), FamilyRole.CHILD, Instant.now()));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Long account(String name, AccountOwnerType ownerType, Long ownerPersonId, Visibility visibility) {
        return accountRepository.saveAndFlush(new Account(familyId, name, AssetType.BANK, ownerType, ownerPersonId, visibility)).getId();
    }

    private Long expense(Long sourceAccountId, Long createdBy, BigDecimal amount, boolean visibleToGrantees) {
        FamilyContext.set(new AuthUser(createdBy, 1L, familyId, FamilyRole.PARENT));
        return transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                amount, "KRW", sourceAccountId, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, null,
                TransactionSource.MANUAL, visibleToGrantees)).getId();
    }

    private void actAs(Long personId, FamilyRole role) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, role));
    }

    @Test
    void 공유계좌에서_B가_쓴_지출은_A의_ACCOUNT_OWNER에_B의_ACTOR에만_잡힌다() {
        Long a1 = account("A개인", AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, b, true, false, null));
        expense(a1, b, new BigDecimal("10000"), false);

        actAs(a, FamilyRole.PARENT);
        StatisticsResponse asA = statisticsService.statistics(null, null, null, "ACCOUNT_OWNER", null);
        assertThat(asA.totalExpense()).isEqualByComparingTo(new BigDecimal("10000"));
        assertThat(asA.spentByOthers()).isEqualByComparingTo(new BigDecimal("10000"));
        assertThat(asA.byActor()).extracting(ActorStat::personId).contains(b);

        actAs(b, FamilyRole.PARENT);
        StatisticsResponse asBActor = statisticsService.statistics(null, null, null, "ACTOR", null);
        assertThat(asBActor.totalExpense()).isEqualByComparingTo(new BigDecimal("10000"));

        StatisticsResponse asBOwner = statisticsService.statistics(null, null, null, "ACCOUNT_OWNER", null);
        assertThat(asBOwner.totalExpense()).isEqualByComparingTo(BigDecimal.ZERO); // B는 a1 소유자가 아니므로 제외
    }

    @Test
    void 공용계좌_지출은_ACCOUNT_OWNER에서_빠지고_familyAccountSpending에_잡힌다() {
        Long fam = account("생활비", AccountOwnerType.FAMILY, null, Visibility.FAMILY);
        expense(fam, a, new BigDecimal("5000"), false);

        actAs(a, FamilyRole.PARENT);
        StatisticsResponse owner = statisticsService.statistics(null, null, null, "ACCOUNT_OWNER", null);
        assertThat(owner.totalExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(owner.familyAccountSpending()).isEqualByComparingTo(new BigDecimal("5000"));

        StatisticsResponse actor = statisticsService.statistics(null, null, null, "ACTOR", null);
        assertThat(actor.totalExpense()).isEqualByComparingTo(new BigDecimal("5000"));
    }

    @Test
    void 마스킹_행은_어떤_basis_결과에도_familyAccountSpending에도_없다() {
        Long a1 = account("A개인", AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, b, false, true, null));
        expense(a1, a, new BigDecimal("9000"), false); // visibleToGrantees=false → B 에게는 마스킹

        actAs(b, FamilyRole.PARENT);
        StatisticsResponse owner = statisticsService.statistics(null, null, null, "ACCOUNT_OWNER", null);
        StatisticsResponse actor = statisticsService.statistics(null, null, null, "ACTOR", null);
        assertThat(owner.totalExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(owner.familyAccountSpending()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(actor.totalExpense()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(owner.byActor()).isEmpty();
    }

    @Test
    void 공개꺼진_자녀를_memberId로_고르면_부모가_볼_수_있는_것만_ACTOR에_잡힌다() {
        PersonSetting childSetting = new PersonSetting(c, DetailLevel.FULL);
        childSetting.changeShareLedgerWithParents(false);
        settingRepository.saveAndFlush(childSetting);

        Long c1 = account("C용돈", AccountOwnerType.PERSON, c, Visibility.PRIVATE);
        Long a1 = account("A개인", AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, c, true, false, null));

        expense(c1, c, new BigDecimal("3000"), false); // A 에게는 전혀 안 보임(R3 꺼짐, R2·R1 해당 없음)
        expense(a1, c, new BigDecimal("2000"), false); // A 소유 계좌 → R2로 A 에게 보임

        actAs(a, FamilyRole.PARENT);
        StatisticsResponse response = statisticsService.statistics(null, null, null, "ACTOR", c);
        assertThat(response.totalExpense()).isEqualByComparingTo(new BigDecimal("2000"));
        assertThat(response.ownSpending()).isEqualByComparingTo(new BigDecimal("2000"));
    }

    @Test
    void 자녀가_memberId로_부모를_고르면_422() {
        actAs(c, FamilyRole.CHILD);
        assertThatThrownBy(() -> statisticsService.statistics(null, null, null, "ACTOR", a))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void basis_없으면_레거시이고_새_필드는_familyAccountSpending만_채워진다() {
        Long fam = account("생활비", AccountOwnerType.FAMILY, null, Visibility.FAMILY);
        Long a1 = account("A개인", AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        expense(fam, a, new BigDecimal("5000"), false);
        expense(a1, a, new BigDecimal("1000"), false);

        actAs(a, FamilyRole.PARENT);
        StatisticsResponse legacy = statisticsService.statistics(null, null, null);
        StatisticsResponse legacyViaOverload = statisticsService.statistics(null, null, null, null, null);

        assertThat(legacy.totalExpense()).isEqualByComparingTo(new BigDecimal("6000")); // basis 미적용 = 전부 합산
        assertThat(legacy.totalExpense()).isEqualByComparingTo(legacyViaOverload.totalExpense());
        assertThat(legacy.basis()).isNull();
        assertThat(legacy.ownSpending()).isNull();
        assertThat(legacy.spentByOthers()).isNull();
        assertThat(legacy.byActor()).isEmpty();
        assertThat(legacy.familyAccountSpending()).isEqualByComparingTo(new BigDecimal("5000")); // 예외적으로 채워짐
    }

    @Test
    void basis가_허용값이_아니면_422() {
        actAs(a, FamilyRole.PARENT);
        assertThatThrownBy(() -> statisticsService.statistics(null, null, null, "FOO", null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 목록_FAMILY_ACCOUNTS와_MEMBER_ACCOUNTS는_조건대로_걸리고_자녀는_MEMBER_ACCOUNTS에서_422() {
        Long fam = account("생활비", AccountOwnerType.FAMILY, null, Visibility.FAMILY);
        Long a1 = account("A개인", AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, b, true, false, null));
        Long txFam = expense(fam, a, new BigDecimal("5000"), false);
        Long txA1ByB = expense(a1, b, new BigDecimal("10000"), false);
        Long c1 = account("C용돈", AccountOwnerType.PERSON, c, Visibility.PRIVATE);
        expense(c1, c, new BigDecimal("3000"), false);

        actAs(a, FamilyRole.PARENT);
        PageResponse<TransactionResponse> familyAccounts = transactionService.list(
                null, null, null, null, null, null, null, "FAMILY_ACCOUNTS", null, 0, 50);
        assertThat(familyAccounts.content()).extracting(TransactionResponse::id).containsExactly(txFam);

        PageResponse<TransactionResponse> memberAccounts = transactionService.list(
                null, null, null, null, null, null, null, "MEMBER_ACCOUNTS", a, 0, 50);
        assertThat(memberAccounts.content()).extracting(TransactionResponse::id).containsExactlyInAnyOrder(txA1ByB);

        actAs(c, FamilyRole.CHILD);
        assertThatThrownBy(() -> transactionService.list(
                null, null, null, null, null, null, null, "MEMBER_ACCOUNTS", a, 0, 50))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 설정_행없음_저장후_필드없는_PUT은_값을_유지한다() {
        actAs(a, FamilyRole.PARENT);
        assertThat(personSettingService.resolveStatsBasis(a)).isEqualTo(StatsBasis.ACCOUNT_OWNER); // 부모 기본값
        actAs(c, FamilyRole.CHILD);
        assertThat(personSettingService.resolveStatsBasis(c)).isEqualTo(StatsBasis.ACTOR); // 자녀 기본값

        actAs(a, FamilyRole.PARENT);
        var saved = personSettingService.updateMySettings(
                DetailLevel.FULL, com.familyos.person.entity.ViewMode.CALENDAR,
                com.familyos.person.entity.ViewMode.CALENDAR, com.familyos.person.entity.ViewMode.CALENDAR,
                null, StatsBasis.ACTOR);
        assertThat(saved.statsDefaultBasis()).isEqualTo(StatsBasis.ACTOR);

        var afterNoFieldPut = personSettingService.updateMySettings(
                DetailLevel.FULL, com.familyos.person.entity.ViewMode.CALENDAR,
                com.familyos.person.entity.ViewMode.CALENDAR, com.familyos.person.entity.ViewMode.CALENDAR,
                null, null); // statsDefaultBasis 필드 없음 = 유지
        assertThat(afterNoFieldPut.statsDefaultBasis()).isEqualTo(StatsBasis.ACTOR);
    }

    @Test
    void 계좌별_지출은_마스킹_행이_빠지고_다른_가족이_섞이지_않는다() {
        Long a1 = account("A개인", AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        grantRepository.saveAndFlush(new AccountGrant(familyId, a1, b, false, true, null));
        expense(a1, a, new BigDecimal("9000"), false); // visibleToGrantees=false → B 에게는 마스킹
        expense(a1, a, new BigDecimal("4000"), true);  // visibleToGrantees=true → B 에게 보임

        Long otherFamilyId = familyRepository.saveAndFlush(new Family("다른가족")).getId();
        Long otherPerson = personRepository.saveAndFlush(new Person("타가족", null, null)).getId();
        FamilyContext.set(new AuthUser(otherPerson, 1L, otherFamilyId, FamilyRole.PARENT));
        Long otherAccount = accountRepository.saveAndFlush(new Account(otherFamilyId, "타계좌",
                AssetType.BANK, AccountOwnerType.PERSON, otherPerson, Visibility.PRIVATE)).getId();
        transactionRepository.saveAndFlush(new Transaction(otherFamilyId, TransactionType.EXPENSE,
                new BigDecimal("99999"), "KRW", otherAccount, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, null,
                TransactionSource.MANUAL, false));

        actAs(a, FamilyRole.PARENT);
        List<AccountSpending> asA = statisticsService.spendingByAccount(null);
        assertThat(asA).extracting(AccountSpending::accountId).doesNotContain(otherAccount);
        assertThat(asA.stream().filter(s -> s.accountId().equals(a1)).findFirst().orElseThrow().expense())
                .isEqualByComparingTo(new BigDecimal("13000")); // A 는 소유자 → 마스킹과 무관하게 전부 보임

        actAs(b, FamilyRole.PARENT);
        List<AccountSpending> asB = statisticsService.spendingByAccount(null);
        assertThat(asB.stream().filter(s -> s.accountId().equals(a1)).findFirst().orElseThrow().expense())
                .isEqualByComparingTo(new BigDecimal("4000")); // B 에게는 마스킹된 9000 제외, 4000만
    }

    @Test
    void 계좌별_지출_month_형식이_틀리면_422() {
        actAs(a, FamilyRole.PARENT);
        assertThatThrownBy(() -> statisticsService.spendingByAccount("2026/01"))
                .isInstanceOf(BusinessException.class);
    }
}
