package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.LedgerRejectReason;
import com.familyos.ledger.dto.AccountRequest;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * AccountService — 계좌 소유 규칙(생성·불변) + 관리 권한(LedgerAccessPolicy, architecture/16 §8-T3).
 */
@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long P = 10L;  // 부모 me
    private static final Long P2 = 20L; // 다른 부모
    private static final Long C = 30L;  // 자녀

    @Mock AccountRepository accountRepository;
    @Mock FamilyMembershipRepository membershipRepository;
    @Mock PersonSettingRepository settingRepository;
    @Mock SoftDeleteSupport softDeleteSupport;

    LedgerAccessPolicy policy;
    AccountService service;

    @BeforeEach
    void setUp() {
        policy = new LedgerAccessPolicy(membershipRepository, settingRepository);
        service = new AccountService(accountRepository, membershipRepository, policy, softDeleteSupport);
        lenient().when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID))
                .thenReturn(List.of(membership(P, FamilyRole.PARENT), membership(C, FamilyRole.CHILD)));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private static FamilyMembership membership(Long personId, FamilyRole role) {
        Person person = new Person("사람", null, null);
        ReflectionTestUtils.setField(person, "id", personId);
        FamilyMembership m = new FamilyMembership(new Family("가족"), person, role, Instant.now());
        return m;
    }

    private static Account account(Long id, AccountOwnerType ownerType, Long ownerPersonId,
                                    Visibility visibility, Long createdBy) {
        Account a = new Account(FAMILY_ID, "계좌", AssetType.BANK, ownerType, ownerPersonId, visibility);
        ReflectionTestUtils.setField(a, "id", id);
        ReflectionTestUtils.setField(a, "createdBy", createdBy);
        return a;
    }

    private void loginAs(Long personId, FamilyRole role) {
        FamilyContext.set(new AuthUser(personId, 1L, FAMILY_ID, role));
    }

    @Test
    void 부모가_자녀소유_PERSON_계좌_생성_성공() {
        loginAs(P, FamilyRole.PARENT);
        when(membershipRepository.existsByFamily_IdAndPerson_Id(FAMILY_ID, C)).thenReturn(true);
        Account saved = account(100L, AccountOwnerType.PERSON, C, Visibility.PRIVATE, null);
        when(accountRepository.save(any(Account.class))).thenReturn(saved);

        AccountRequest req = new AccountRequest("용돈계좌", AssetType.BANK, AccountOwnerType.PERSON, C, Visibility.PRIVATE);
        AccountResponse res = service.create(req);

        assertThat(res.ownerPersonId()).isEqualTo(C);
    }

    @Test
    void 자녀가_부모소유_계좌_생성시_422_ACCOUNT_OWNER_NOT_ALLOWED() {
        loginAs(C, FamilyRole.CHILD);
        when(membershipRepository.existsByFamily_IdAndPerson_Id(FAMILY_ID, P)).thenReturn(true);

        AccountRequest req = new AccountRequest("부모계좌", AssetType.BANK, AccountOwnerType.PERSON, P, Visibility.PRIVATE);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_NOT_ALLOWED);
    }

    @Test
    void 자녀가_FAMILY_계좌_생성시_422() {
        loginAs(C, FamilyRole.CHILD);

        AccountRequest req = new AccountRequest("공용계좌", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_NOT_ALLOWED);
    }

    @Test
    void update으로_ownerPersonId_변경시_422_ACCOUNT_OWNER_IMMUTABLE() {
        loginAs(P, FamilyRole.PARENT);
        Account existing = account(1L, AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        when(accountRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));

        AccountRequest req = new AccountRequest("계좌", AssetType.BANK, AccountOwnerType.PERSON, P2, Visibility.PRIVATE);

        assertThatThrownBy(() -> service.update(1L, req))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_IMMUTABLE);
    }

    @Test
    void 관리권한_없는_update은_404() {
        loginAs(P, FamilyRole.PARENT);
        // P2 소유 / PARENTS(L1) — canSee(P)=true 지만 canManage(P)=false
        Account existing = account(1L, AccountOwnerType.PERSON, P2, Visibility.PARENTS, P2);
        when(accountRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));

        AccountRequest req = new AccountRequest("계좌", AssetType.BANK, AccountOwnerType.PERSON, P2, Visibility.PARENTS);

        assertThatThrownBy(() -> service.update(1L, req)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void 관리권한_없는_delete은_404() {
        loginAs(P, FamilyRole.PARENT);
        Account existing = account(1L, AccountOwnerType.PERSON, P2, Visibility.PARENTS, P2);
        when(accountRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(NotFoundException.class);
    }
}
