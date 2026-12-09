package com.familyos.ledger.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.dto.GrantUsage;
import com.familyos.ledger.dto.LimitWarning;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/28 §1.5: 공유 계좌 월 한도 경고를 실 MySQL로 검증한다. {@code GrantAccessIntegrationTest}의
 * 픽스처 방식을 따른다. A(부모, 계좌 소유자) · B(부모, grantee) · C(부모, 제3자 — 8번 404용).
 */
@Transactional
// webEnvironment=MOCK — GrantAccessIntegrationTest 와 같은 이유(TelegramActorResolver 선행 결함 우회).
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class LedgerLimitIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired TransactionService transactionService;
    @Autowired AccountGrantService accountGrantService;

    private Long familyId;
    private Long a; // 부모A, 계좌 소유자
    private Long b; // 부모B, grantee
    private Long c; // 부모C, 제3자

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("S7가족")).getId();
        a = personRepository.saveAndFlush(new Person("부모A", null, null)).getId();
        b = personRepository.saveAndFlush(new Person("부모B", null, null)).getId();
        c = personRepository.saveAndFlush(new Person("부모C", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(a).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(b).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(c).orElseThrow(), FamilyRole.PARENT, Instant.now()));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Long account(AccountOwnerType ownerType, Long ownerPersonId) {
        return accountRepository.saveAndFlush(
                new Account(familyId, "계좌", AssetType.BANK, ownerType, ownerPersonId, Visibility.PRIVATE)).getId();
    }

    private void grant(Long accountId, Long granteePersonId, Long monthlyLimit) {
        grantRepository.saveAndFlush(new AccountGrant(familyId, accountId, granteePersonId, true, false, monthlyLimit));
    }

    private void actAs(Long personId) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));
    }

    private TransactionRequest expenseReq(Long accountId, BigDecimal amount, Instant occurredAt) {
        return new TransactionRequest(TransactionType.EXPENSE, amount, "KRW", accountId, null, null, null,
                Visibility.PRIVATE, occurredAt, null, null, TransactionSource.MANUAL, null, null);
    }

    @Test
    void 한도초과하면_EXCEEDED_경고를_담아_저장은_성공한다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 300_000L);
        actAs(b);
        transactionService.create(expenseReq(a1, new BigDecimal("290000"), Instant.now()));

        TransactionResponse res = transactionService.create(expenseReq(a1, new BigDecimal("20000"), Instant.now()));

        assertThat(res.warnings()).hasSize(1);
        LimitWarning w = res.warnings().get(0);
        assertThat(w.code()).isEqualTo(LimitWarning.LIMIT_EXCEEDED);
        assertThat(w.used()).isEqualByComparingTo("310000");
        assertThat(w.remaining()).isEqualByComparingTo("-10000");
    }

    @Test
    void 사용률80퍼센트_이상이면_NEAR_경고다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 100_000L);
        actAs(b);

        TransactionResponse res = transactionService.create(expenseReq(a1, new BigDecimal("85000"), Instant.now()));

        assertThat(res.warnings()).hasSize(1);
        assertThat(res.warnings().get(0).code()).isEqualTo(LimitWarning.LIMIT_NEAR);
    }

    @Test
    void 초과와_80퍼센트가_둘다_해당하면_EXCEEDED만_담는다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 100_000L);
        actAs(b);
        transactionService.create(expenseReq(a1, new BigDecimal("70000"), Instant.now()));

        TransactionResponse res = transactionService.create(expenseReq(a1, new BigDecimal("50000"), Instant.now()));

        assertThat(res.warnings()).hasSize(1);
        assertThat(res.warnings().get(0).code()).isEqualTo(LimitWarning.LIMIT_EXCEEDED);
    }

    @Test
    void 수정하면_기존_금액이_이중으로_세어지지_않는다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 50_000L);
        actAs(b);
        transactionService.create(expenseReq(a1, new BigDecimal("15000"), Instant.now())); // 다른 사용

        TransactionResponse created = transactionService.create(expenseReq(a1, new BigDecimal("10000"), Instant.now()));
        TransactionResponse updated = transactionService.update(created.id(), expenseReq(a1, new BigDecimal("40000"), Instant.now()));

        assertThat(updated.warnings()).hasSize(1);
        LimitWarning w = updated.warnings().get(0);
        assertThat(w.code()).isEqualTo(LimitWarning.LIMIT_EXCEEDED);
        assertThat(w.used()).isEqualByComparingTo("55000"); // 15000 + 40000 (10000 이 이중으로 세어지면 65000)
    }

    @Test
    void 소유자_직접입력_공용계좌_한도없음은_경고가_없다() {
        // 소유자 A가 자기 계좌로 입력 — grant 자체가 없음(grant는 B 대상)
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 300_000L);
        actAs(a);
        TransactionResponse byOwner = transactionService.create(expenseReq(a1, new BigDecimal("999999"), Instant.now()));
        assertThat(byOwner.warnings()).isEmpty();

        // 공용 계좌 — grant 대상이 될 수 없는 계좌 유형
        Long fam = account(AccountOwnerType.FAMILY, null);
        actAs(b);
        TransactionResponse byFamilyAccount = transactionService.create(expenseReq(fam, new BigDecimal("999999"), Instant.now()));
        assertThat(byFamilyAccount.warnings()).isEmpty();

        // 한도 null
        Long a2 = account(AccountOwnerType.PERSON, a);
        grant(a2, b, null);
        TransactionResponse noLimit = transactionService.create(expenseReq(a2, new BigDecimal("999999"), Instant.now()));
        assertThat(noLimit.warnings()).isEmpty();
    }

    @Test
    void 지난달_날짜로_입력하면_지난달_사용액_기준으로_판정한다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 100_000L);
        actAs(b);
        Instant lastMonth = Instant.now().minus(31, ChronoUnit.DAYS);

        TransactionResponse res = transactionService.create(expenseReq(a1, new BigDecimal("85000"), lastMonth));

        assertThat(res.warnings()).hasSize(1);
        assertThat(res.warnings().get(0).month()).isNotEqualTo(currentMonthKey());

        // 이번 달 합계에는 안 들어간다 — limits API(이번 달 기본값)로 재확인.
        actAs(a);
        List<GrantUsage> thisMonth = accountGrantService.limits(a1, null);
        assertThat(thisMonth).filteredOn(g -> g.personId().equals(b))
                .first()
                .satisfies(g -> assertThat(g.used()).isEqualByComparingTo(BigDecimal.ZERO));
    }

    private String currentMonthKey() {
        return java.time.YearMonth.now(java.time.ZoneId.of("Asia/Seoul")).toString();
    }

    @Test
    void 삭제된_거래는_합계에서_제외된다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 100_000L);
        actAs(b);
        TransactionResponse first = transactionService.create(expenseReq(a1, new BigDecimal("90000"), Instant.now()));
        transactionService.delete(first.id());

        TransactionResponse second = transactionService.create(expenseReq(a1, new BigDecimal("1000"), Instant.now()));

        assertThat(second.warnings()).isEmpty(); // 삭제된 90000 은 빠지므로 1000/100000 = 1%
    }

    @Test
    void limits_API_권한_3분기와_month_형식검증() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 100_000L);

        actAs(a); // 소유자 — 전체
        List<GrantUsage> asOwner = accountGrantService.limits(a1, null);
        assertThat(asOwner).extracting(GrantUsage::personId).containsExactly(b);

        actAs(b); // grantee — 본인 줄만
        List<GrantUsage> asGrantee = accountGrantService.limits(a1, null);
        assertThat(asGrantee).hasSize(1);
        assertThat(asGrantee.get(0).personId()).isEqualTo(b);

        actAs(c); // 제3자 — 404
        assertThatThrownBy(() -> accountGrantService.limits(a1, null)).isInstanceOf(NotFoundException.class);

        actAs(a);
        assertThatThrownBy(() -> accountGrantService.limits(a1, "not-a-month")).isInstanceOf(BusinessException.class);
    }

    @Test
    void grant_해제_뒤_과거_거래_수정은_기존_규칙대로_저장되고_경고가_없다() {
        Long a1 = account(AccountOwnerType.PERSON, a);
        grant(a1, b, 50_000L);
        actAs(b);
        TransactionResponse created = transactionService.create(expenseReq(a1, new BigDecimal("10000"), Instant.now()));
        assertThat(created.warnings()).isEmpty(); // 10000/50000 = 20%, 아직 경고 아님

        actAs(a);
        accountGrantService.delete(a1, b);

        actAs(b);
        TransactionResponse updated = transactionService.update(created.id(), expenseReq(a1, new BigDecimal("11000"), Instant.now()));

        assertThat(updated.warnings()).isEmpty(); // grant 가 없으므로 한도 판정 대상이 아님
    }
}
