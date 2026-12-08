package com.familyos.ledger.mapper;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * architecture/17 §9-T3: 거래 열람 매트릭스(R1·R2·R3·R5 + 형제 간 비공개)를 실 MySQL
 * (LedgerAccessFragments.txVisible)로 검증한다. 부모 P1·P2, 자녀 C1(공개)·C2(비공개).
 *
 * <p>각 테스트 메서드가 자기만의 Family 를 만들어 격리한다(@Transactional 롤백).
 * 서비스 계층(TransactionService)을 거치지 않고 리포지토리로 직접 적재한다 — 열람 규칙만 단위로 검증.
 */
@Transactional
class TransactionQueryMapperIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired PersonSettingRepository settingRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired TransactionQueryMapper queryMapper;

    private Long familyId;
    private Long p1;
    private Long p2;
    private Long c1; // 공개(open) — 설정 행 없음(기본값)
    private Long c2; // 비공개(closed) — share_ledger_with_parents=false

    private Long a1;   // P1 개인
    private Long famAcc; // 공용
    private Long k1;   // C1 개인
    private Long k2;   // C2 개인
    private Long a1d;  // P1 개인, 소프트삭제

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("T3가족")).getId();
        p1 = personRepository.saveAndFlush(new Person("부모1", null, null)).getId();
        p2 = personRepository.saveAndFlush(new Person("부모2", null, null)).getId();
        c1 = personRepository.saveAndFlush(new Person("자녀1", null, null)).getId();
        c2 = personRepository.saveAndFlush(new Person("자녀2", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p1).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p2).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(c1).orElseThrow(), FamilyRole.CHILD, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(c2).orElseThrow(), FamilyRole.CHILD, Instant.now()));

        PersonSetting c2Setting = new PersonSetting(c2, DetailLevel.FULL);
        c2Setting.changeShareLedgerWithParents(false);
        settingRepository.saveAndFlush(c2Setting);
        // c1 은 설정 행 없음 → 기본값(공개)

        a1 = accountRepository.saveAndFlush(
                new Account(familyId, "P1개인", AssetType.BANK, AccountOwnerType.PERSON, p1, Visibility.PRIVATE)).getId();
        famAcc = accountRepository.saveAndFlush(
                new Account(familyId, "공용", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY)).getId();
        k1 = accountRepository.saveAndFlush(
                new Account(familyId, "C1개인", AssetType.BANK, AccountOwnerType.PERSON, c1, Visibility.PRIVATE)).getId();
        k2 = accountRepository.saveAndFlush(
                new Account(familyId, "C2개인", AssetType.BANK, AccountOwnerType.PERSON, c2, Visibility.PRIVATE)).getId();

        Account a1dAccount = accountRepository.saveAndFlush(
                new Account(familyId, "P1개인(삭제됨)", AssetType.BANK, AccountOwnerType.PERSON, p1, Visibility.PRIVATE));
        a1d = a1dAccount.getId();
        accountRepository.delete(a1dAccount); // soft-delete (@SoftDelete)
        accountRepository.flush();
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Long save(Long creator, TransactionType type, Visibility visibility,
                      Long source, Long target) {
        FamilyContext.set(new AuthUser(creator, 1L, familyId, FamilyRole.PARENT));
        return transactionRepository.saveAndFlush(new Transaction(familyId, type,
                new BigDecimal("1000"), "KRW", source, target, null, null,
                visibility, SettlementStatus.NONE, Instant.now(), null, null, TransactionSource.MANUAL, false)).getId();
    }

    /** 주어진 거래가 각 뷰어(P1/P2/C1/C2)에게 보이는지 — 매트릭스 한 행과 비교. */
    private void assertVisibleTo(Long txId, boolean expectedP1, boolean expectedP2,
                                 boolean expectedC1, boolean expectedC2) {
        Set<Long> parentIds = Set.of(p1, p2);
        Set<Long> openChildIds = Set.of(c1); // C1 공개, C2 비공개

        assertThat(visible(txId, p1, true, parentIds, openChildIds)).as("P1").isEqualTo(expectedP1);
        assertThat(visible(txId, p2, true, parentIds, openChildIds)).as("P2").isEqualTo(expectedP2);
        assertThat(visible(txId, c1, false, parentIds, openChildIds)).as("C1").isEqualTo(expectedC1);
        assertThat(visible(txId, c2, false, parentIds, openChildIds)).as("C2").isEqualTo(expectedC2);
    }

    private boolean visible(Long txId, Long viewerId, boolean isParent,
                            Set<Long> parentIds, Set<Long> openChildIds) {
        return queryMapper.findVisibleRow(familyId, viewerId, isParent, parentIds, openChildIds, Set.of(), txId) != null;
    }

    @Test
    void P1_작성_PRIVATE_A1_R1() {
        Long tx = save(p1, TransactionType.EXPENSE, Visibility.PRIVATE, a1, null);
        assertVisibleTo(tx, true, false, false, false);
    }

    @Test
    void P2_작성_PRIVATE_A1_R1_P2_R2_P1() {
        Long tx = save(p2, TransactionType.EXPENSE, Visibility.PRIVATE, a1, null);
        assertVisibleTo(tx, true, true, false, false);
    }

    @Test
    void P1_작성_PRIVATE_공용계좌_R2_공용은_부모() {
        Long tx = save(p1, TransactionType.EXPENSE, Visibility.PRIVATE, famAcc, null);
        assertVisibleTo(tx, true, true, false, false);
    }

    @Test
    void P1_작성_FAMILY_A1_R5_부모작성() {
        Long tx = save(p1, TransactionType.EXPENSE, Visibility.FAMILY, a1, null);
        assertVisibleTo(tx, true, true, true, true);
    }

    @Test
    void C1_작성_PRIVATE_K1_R3_open_R1() {
        Long tx = save(c1, TransactionType.EXPENSE, Visibility.PRIVATE, k1, null);
        assertVisibleTo(tx, true, true, true, false);
    }

    @Test
    void C2_작성_PRIVATE_K2_R3_closed() {
        Long tx = save(c2, TransactionType.EXPENSE, Visibility.PRIVATE, k2, null);
        assertVisibleTo(tx, false, false, false, true);
    }

    @Test
    void C2_작성_PARENTS_K2_R5_PARENTS_자동열람_꺼도_명시공개는_보임() {
        Long tx = save(c2, TransactionType.EXPENSE, Visibility.PARENTS, k2, null);
        assertVisibleTo(tx, true, true, false, true);
    }

    @Test
    void C2_작성_FAMILY_공용계좌_R5_공용계좌() {
        Long tx = save(c2, TransactionType.EXPENSE, Visibility.FAMILY, famAcc, null);
        assertVisibleTo(tx, true, true, true, true);
    }

    @Test
    void C1_작성_FAMILY_K1_형제간_비공개() {
        Long tx = save(c1, TransactionType.EXPENSE, Visibility.FAMILY, k1, null);
        assertVisibleTo(tx, true, true, true, false);
    }

    /**
     * 핵심 검증 행(용돈 TRANSFER): P1(부모) → K2(C2 소유 계좌) 이체. P1 은 R1(작성자), C2 는 R2(입금 계좌
     * 소유자)로 본다. P2 는 A1·K2 어느 쪽 소유자도 아니고, C1 은 R1/R2/R3/R5 어느 것도 해당 없어 못 본다.
     */
    @Test
    void P1에서_K2로_TRANSFER_용돈_PRIVATE_R1_P1_R2_입금계좌주인_C2() {
        Long tx = save(p1, TransactionType.TRANSFER, Visibility.PRIVATE, a1, k2);
        assertVisibleTo(tx, true, false, false, true);
    }

    @Test
    void P1_작성_PRIVATE_삭제된계좌_조인에_deleted조건없음() {
        Long tx = save(p1, TransactionType.EXPENSE, Visibility.PRIVATE, a1d, null);
        assertVisibleTo(tx, true, false, false, false);
    }
}
