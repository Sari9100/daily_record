package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.GrantRequest;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 계좌 공유(grant) API 규칙(architecture/25 §3.3·§6-2). 실제 응답 조립은 {@link AccountService} 에
 * 위임하므로, 그 레포지토리 의존성도 함께 mock 한다(별도 Spring 컨텍스트 없이 순수 단위 테스트).
 */
@ExtendWith(MockitoExtension.class)
class AccountGrantServiceTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long OWNER = 10L; // 부모, 계좌 소유자
    private static final Long OTHER_PARENT = 20L;
    private static final Long CHILD = 30L;
    private static final Long ACCOUNT_ID = 100L;

    @Mock com.familyos.ledger.repository.AccountRepository accountRepository;
    @Mock AccountGrantRepository grantRepository;
    @Mock FamilyMembershipRepository membershipRepository;
    @Mock PersonSettingRepository settingRepository;
    @Mock SoftDeleteSupport softDeleteSupport;
    @Mock LedgerLimitService limitService;
    @Mock org.springframework.context.ApplicationEventPublisher eventPublisher;

    LedgerAccessPolicy policy;
    AccountService accountService;
    AccountGrantService grantService;

    @BeforeEach
    void setUp() {
        policy = new LedgerAccessPolicy(membershipRepository, settingRepository, grantRepository);
        accountService = new AccountService(accountRepository, grantRepository, membershipRepository, policy, softDeleteSupport);
        grantService = new AccountGrantService(accountService, grantRepository, membershipRepository, policy, softDeleteSupport, limitService, eventPublisher);

        FamilyContext.set(new AuthUser(OWNER, 1L, FAMILY_ID, FamilyRole.PARENT));
        lenient().when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, OWNER)).thenReturn(List.of());
        // [S5] viewer()가 viewerFor()에 위임하면서 isParent가 AuthUser 클레임이 아니라 이 멤버십 목록에서
        // 계산된다(LedgerAccessPolicy.viewerFor) — 비어 있으면 OWNER도 isParent=false가 되어 버린다.
        lenient().when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(fullMembership());
    }

    private static Person person(Long id) {
        Person p = new Person("사람" + id, null, null);
        ReflectionTestUtils.setField(p, "id", id);
        return p;
    }

    private static FamilyMembership membership(Family family, Long personId, FamilyRole role) {
        return new FamilyMembership(family, person(personId), role, Instant.now());
    }

    private static List<FamilyMembership> fullMembership() {
        Family family = new Family("가족");
        ReflectionTestUtils.setField(family, "id", FAMILY_ID);
        return List.of(
                membership(family, OWNER, FamilyRole.PARENT),
                membership(family, OTHER_PARENT, FamilyRole.PARENT),
                membership(family, CHILD, FamilyRole.CHILD));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Account ownerAccount() {
        Account a = new Account(FAMILY_ID, "계좌", AssetType.BANK, AccountOwnerType.PERSON, OWNER, Visibility.PRIVATE);
        ReflectionTestUtils.setField(a, "id", ACCOUNT_ID);
        ReflectionTestUtils.setField(a, "createdBy", OWNER);
        return a;
    }

    @Test
    void 소유자가_아니면_404() {
        FamilyContext.clear();
        FamilyContext.set(new AuthUser(OTHER_PARENT, 2L, FAMILY_ID, FamilyRole.PARENT));
        lenient().when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, OTHER_PARENT)).thenReturn(List.of());
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));

        assertThatThrownBy(() -> grantService.put(ACCOUNT_ID, CHILD, new GrantRequest(true, false, null)))
                .isInstanceOf(NotFoundException.class);
        verify(grantRepository, never()).save(any());
    }

    @Test
    void FAMILY_계좌는_GRANT_OWNER_NOT_PARENT() {
        Account family = new Account(FAMILY_ID, "공용", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY);
        ReflectionTestUtils.setField(family, "id", ACCOUNT_ID);
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(family));

        assertThatThrownBy(() -> grantService.put(ACCOUNT_ID, CHILD, new GrantRequest(true, false, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(com.familyos.ledger.access.LedgerRejectReason.GRANT_OWNER_NOT_PARENT);
    }

    @Test
    void 자녀_소유_계좌는_GRANT_OWNER_NOT_PARENT() {
        FamilyContext.clear();
        FamilyContext.set(new AuthUser(CHILD, 3L, FAMILY_ID, FamilyRole.CHILD));
        lenient().when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, CHILD)).thenReturn(List.of());
        Account childOwned = new Account(FAMILY_ID, "자녀계좌", AssetType.BANK, AccountOwnerType.PERSON, CHILD, Visibility.PRIVATE);
        ReflectionTestUtils.setField(childOwned, "id", ACCOUNT_ID);
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(childOwned));

        assertThatThrownBy(() -> grantService.put(ACCOUNT_ID, OTHER_PARENT, new GrantRequest(true, false, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(com.familyos.ledger.access.LedgerRejectReason.GRANT_OWNER_NOT_PARENT);
    }

    @Test
    void 본인을_대상으로_하면_GRANT_INVALID_TARGET() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));

        assertThatThrownBy(() -> grantService.put(ACCOUNT_ID, OWNER, new GrantRequest(true, false, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(com.familyos.ledger.access.LedgerRejectReason.GRANT_INVALID_TARGET);
    }

    @Test
    void 가족구성원이_아니면_GRANT_INVALID_TARGET() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));
        when(membershipRepository.existsByFamily_IdAndPerson_Id(FAMILY_ID, 999L)).thenReturn(false);

        assertThatThrownBy(() -> grantService.put(ACCOUNT_ID, 999L, new GrantRequest(true, false, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(com.familyos.ledger.access.LedgerRejectReason.GRANT_INVALID_TARGET);
    }

    @Test
    void 정상_공유_생성은_저장되고_응답은_AccountResponse다() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));
        when(membershipRepository.existsByFamily_IdAndPerson_Id(FAMILY_ID, CHILD)).thenReturn(true);
        when(grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(FAMILY_ID, ACCOUNT_ID, CHILD))
                .thenReturn(Optional.empty());
        when(grantRepository.findByFamilyIdAndAccountIdIn(FAMILY_ID, List.of(ACCOUNT_ID))).thenReturn(List.of());

        AccountResponse res = grantService.put(ACCOUNT_ID, CHILD, new GrantRequest(true, false, null));

        ArgumentCaptor<AccountGrant> captor = ArgumentCaptor.forClass(AccountGrant.class);
        verify(grantRepository).save(captor.capture());
        assertThat(captor.getValue().getGranteePersonId()).isEqualTo(CHILD);
        assertThat(captor.getValue().isCanSpend()).isTrue();
        assertThat(captor.getValue().isCanViewAll()).isFalse();
        assertThat(res.id()).isEqualTo(ACCOUNT_ID);
    }

    @Test
    void canSpend_canViewAll_둘다_false면_해제와_같다() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));
        when(membershipRepository.existsByFamily_IdAndPerson_Id(FAMILY_ID, CHILD)).thenReturn(true);
        AccountGrant existing = new AccountGrant(FAMILY_ID, ACCOUNT_ID, CHILD, true, false, null);
        when(grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(FAMILY_ID, ACCOUNT_ID, CHILD))
                .thenReturn(Optional.of(existing));
        when(grantRepository.findByFamilyIdAndAccountIdIn(FAMILY_ID, List.of(ACCOUNT_ID))).thenReturn(List.of());

        grantService.put(ACCOUNT_ID, CHILD, new GrantRequest(false, false, null));

        verify(softDeleteSupport).softDelete(existing, grantRepository);
        verify(grantRepository, never()).save(any());
    }

    @Test
    void 기존_grant가_있으면_갱신한다() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));
        when(membershipRepository.existsByFamily_IdAndPerson_Id(FAMILY_ID, CHILD)).thenReturn(true);
        AccountGrant existing = new AccountGrant(FAMILY_ID, ACCOUNT_ID, CHILD, true, false, null);
        when(grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(FAMILY_ID, ACCOUNT_ID, CHILD))
                .thenReturn(Optional.of(existing));
        when(grantRepository.findByFamilyIdAndAccountIdIn(FAMILY_ID, List.of(ACCOUNT_ID))).thenReturn(List.of(existing));

        grantService.put(ACCOUNT_ID, CHILD, new GrantRequest(true, true, 50000L));

        assertThat(existing.isCanViewAll()).isTrue();
        assertThat(existing.getMonthlyLimit()).isEqualTo(50000L);
        verify(grantRepository, never()).save(any());
    }

    @Test
    void 해제시_alive_grant가_없으면_404() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));
        when(grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(FAMILY_ID, ACCOUNT_ID, CHILD))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> grantService.delete(ACCOUNT_ID, CHILD)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void 해제는_soft_delete다() {
        when(accountRepository.findByIdAndFamilyId(ACCOUNT_ID, FAMILY_ID)).thenReturn(Optional.of(ownerAccount()));
        AccountGrant existing = new AccountGrant(FAMILY_ID, ACCOUNT_ID, CHILD, true, false, null);
        when(grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(FAMILY_ID, ACCOUNT_ID, CHILD))
                .thenReturn(Optional.of(existing));
        when(grantRepository.findByFamilyIdAndAccountIdIn(FAMILY_ID, List.of(ACCOUNT_ID))).thenReturn(List.of());

        grantService.delete(ACCOUNT_ID, CHILD);

        verify(softDeleteSupport).softDelete(existing, grantRepository);
    }
}
