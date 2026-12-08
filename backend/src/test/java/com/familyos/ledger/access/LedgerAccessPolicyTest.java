package com.familyos.ledger.access;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.MemberColor;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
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
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.when;

/**
 * LedgerAccessPolicy 매트릭스 검증 (architecture/16 §8-T1, architecture/25 §3.2·§6).
 * canSee/canManage/usability 는 ViewerContext 를 직접 구성해 순수 단위로 검증한다(DB 접근 없음).
 */
@ExtendWith(MockitoExtension.class)
class LedgerAccessPolicyTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long P = 100L;  // 부모 me
    private static final Long P2 = 200L; // 다른 부모
    private static final Long C = 300L;  // 자녀

    @Mock FamilyMembershipRepository membershipRepository;
    @Mock PersonSettingRepository settingRepository;
    @Mock AccountGrantRepository grantRepository;

    private LedgerAccessPolicy policy;

    /** @Mock 필드는 MockitoExtension 이 인스턴스 생성 "이후"(postProcessTestInstance) 주입하므로,
     * 필드 초기화식이 아니라 @BeforeEach 에서 생성해야 의존성이 null 로 캡처되지 않는다. */
    @BeforeEach
    void setUpPolicy() {
        policy = new LedgerAccessPolicy(membershipRepository, settingRepository, grantRepository);
    }

    private static ViewerContext parentView() {
        return parentView(Map.of());
    }

    private static ViewerContext parentView(Map<Long, ViewerContext.GrantView> grants) {
        return new ViewerContext(P, FAMILY_ID, true, Set.of(P, P2), Set.of(C), Set.of(C), grants);
    }

    private static ViewerContext childView() {
        return new ViewerContext(C, FAMILY_ID, false, Set.of(P, P2), Set.of(C), Set.of(C), Map.of());
    }

    private static Account account(AccountOwnerType ownerType, Long ownerPersonId, Visibility visibility, Long createdBy) {
        return account(1L, ownerType, ownerPersonId, visibility, createdBy);
    }

    private static Account account(Long id, AccountOwnerType ownerType, Long ownerPersonId, Visibility visibility, Long createdBy) {
        Account a = new Account(FAMILY_ID, "계좌", AssetType.BANK, ownerType, ownerPersonId, visibility);
        ReflectionTestUtils.setField(a, "id", id);
        ReflectionTestUtils.setField(a, "createdBy", createdBy);
        return a;
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private static Person person(Long id) {
        Person p = new Person("사람" + id, null, null);
        ReflectionTestUtils.setField(p, "id", id);
        return p;
    }

    private static FamilyMembership membership(Family family, Long personId, FamilyRole role) {
        return new FamilyMembership(family, person(personId), role, Instant.now());
    }

    private static PersonSetting settingClosed(Long personId) {
        PersonSetting s = new PersonSetting(personId, com.familyos.person.entity.DetailLevel.FULL);
        s.changeShareLedgerWithParents(false);
        return s;
    }

    // ---- T1: viewer() openChildIds(S2, architecture/17) + grantsByAccount(S3, architecture/25) ----

    @Test
    void viewer_설정행_없는_자녀는_openChildIds에_포함된다() {
        Family family = new Family("가족");
        ReflectionTestUtils.setField(family, "id", FAMILY_ID);
        FamilyContext.set(new AuthUser(P, 1L, FAMILY_ID, FamilyRole.PARENT));
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, P, FamilyRole.PARENT),
                membership(family, C, FamilyRole.CHILD)));
        when(settingRepository.findByPersonIdIn(Set.of(C))).thenReturn(List.of()); // 설정 행 없음
        when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, P)).thenReturn(List.of());

        ViewerContext v = policy.viewer();

        assertThat(v.openChildIds()).containsExactly(C);
        assertThat(v.childPersonIds()).containsExactly(C);
        assertThat(v.parentPersonIds()).doesNotContain(C); // 부모는 children 에 없음
        assertThat(v.grantsByAccount()).isEmpty();
    }

    @Test
    void viewer_shareLedgerWithParents가_false인_자녀는_openChildIds에서_빠진다() {
        Family family = new Family("가족");
        ReflectionTestUtils.setField(family, "id", FAMILY_ID);
        FamilyContext.set(new AuthUser(P, 1L, FAMILY_ID, FamilyRole.PARENT));
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, P, FamilyRole.PARENT),
                membership(family, C, FamilyRole.CHILD)));
        when(settingRepository.findByPersonIdIn(Set.of(C))).thenReturn(List.of(settingClosed(C)));
        when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, P)).thenReturn(List.of());

        ViewerContext v = policy.viewer();

        assertThat(v.openChildIds()).isEmpty();
        assertThat(v.childPersonIds()).containsExactly(C);
    }

    @Test
    void viewer_자녀가_없으면_설정조회를_하지_않는다() {
        Family family = new Family("가족");
        ReflectionTestUtils.setField(family, "id", FAMILY_ID);
        FamilyContext.set(new AuthUser(P, 1L, FAMILY_ID, FamilyRole.PARENT));
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, P, FamilyRole.PARENT),
                membership(family, P2, FamilyRole.PARENT)));
        when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, P)).thenReturn(List.of());

        ViewerContext v = policy.viewer();

        assertThat(v.openChildIds()).isEmpty();
        assertThat(v.childPersonIds()).isEmpty();
        assertThat(v.parentPersonIds()).containsExactlyInAnyOrder(P, P2);
    }

    @Test
    void viewer_내가_받은_grant를_담는다() {
        Family family = new Family("가족");
        ReflectionTestUtils.setField(family, "id", FAMILY_ID);
        FamilyContext.set(new AuthUser(P, 1L, FAMILY_ID, FamilyRole.PARENT));
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, P, FamilyRole.PARENT), membership(family, P2, FamilyRole.PARENT)));
        com.familyos.ledger.entity.AccountGrant g = new com.familyos.ledger.entity.AccountGrant(
                FAMILY_ID, 9L, P, true, false, null);
        when(grantRepository.findByFamilyIdAndGranteePersonId(FAMILY_ID, P)).thenReturn(List.of(g));

        ViewerContext v = policy.viewer();

        assertThat(v.grantedAccountIds()).containsExactly(9L);
        assertThat(v.grantFor(9L).canSpend()).isTrue();
        assertThat(v.viewAllAccountIds()).isEmpty(); // canViewAll=false
    }

    // ---- T1 매트릭스 ----

    @Test
    void FAMILY_공용_계좌() {
        Account a = account(AccountOwnerType.FAMILY, null, Visibility.FAMILY, P);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isTrue();
        assertThat(policy.usability(a, p).expense().ok()).isTrue();
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isTrue();
        assertThat(policy.usability(a, c).expense().ok()).isTrue();
    }

    @Test
    void P_소유_PRIVATE_계좌() {
        Account a = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isTrue();
        assertThat(policy.usability(a, p).expense().ok()).isTrue();
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
    }

    @Test
    void P2_소유_PRIVATE_계좌() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isFalse();
        assertThat(policy.canManage(a, p)).isFalse();
        assertThat(policy.usability(a, p).expense().ok()).isFalse();
        // [G2] 다른 부모 소유 계좌로의 이체 입금은 grant·canSee와 무관하게 허용(architecture/25 §3.2 L96).
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
        assertThat(policy.usability(a, c).transferTarget().ok()).isFalse(); // 자녀는 G2 대상 아님
    }

    /** [S3, architecture/25 §6] L1(레거시 부모↔부모 PARENTS/FAMILY 자동 공유) 제거 확인 — grant 없으면 못 본다. */
    @Test
    void P2_소유_PARENTS_계좌_grant없으면_L1처럼_보이지않는다() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.PARENTS, P2);
        ViewerContext p = parentView();

        assertThat(policy.canSee(a, p)).isFalse();
        assertThat(policy.canManage(a, p)).isFalse();
        assertThat(policy.usability(a, p).expense().ok()).isFalse();
    }

    @Test
    void P2_소유_FAMILY_계좌_grant없으면_L1처럼_보이지않는다() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.FAMILY, P2);
        ViewerContext p = parentView();

        assertThat(policy.canSee(a, p)).isFalse();
        assertThat(policy.canManage(a, p)).isFalse();
        assertThat(policy.usability(a, p).expense().ok()).isFalse();
    }

    @Test
    void C_소유_P가_생성() {
        Account a = account(AccountOwnerType.PERSON, C, Visibility.PRIVATE, P);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isTrue();
        assertThat(policy.usability(a, p).expense().ok()).isFalse();
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isTrue(); // owner
        assertThat(policy.usability(a, c).expense().ok()).isTrue();
    }

    @Test
    void C_소유_C가_생성() {
        Account a = account(AccountOwnerType.PERSON, C, Visibility.PRIVATE, C);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isFalse();
        assertThat(policy.usability(a, p).expense().ok()).isFalse();
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isTrue();
        assertThat(policy.usability(a, c).expense().ok()).isTrue();
    }

    @Test
    void P2_소유_P가_생성_과거데이터() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isTrue();
        assertThat(policy.usability(a, p).expense().ok()).isFalse();
        // [G2] 다른 부모 소유 계좌로의 이체 입금은 허용(architecture/25 §3.2 L96).
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
        assertThat(policy.usability(a, c).transferTarget().ok()).isFalse(); // 자녀는 G2 대상 아님
    }

    // ---- [S3, architecture/25 §6-1] grantee(공유받음) ----

    @Test
    void grantee_canSee와_relation은_GRANTEE() {
        Account a = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(Map.of(5L, new ViewerContext.GrantView(true, false)));

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.relation(a, p)).isEqualTo("GRANTEE");
        assertThat(policy.canManage(a, p)).isFalse(); // grantee 는 관리 불가
    }

    @Test
    void grantee_canSpend_켜지면_expense_가능() {
        Account a = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(Map.of(5L, new ViewerContext.GrantView(true, false)));

        assertThat(policy.usability(a, p).expense().ok()).isTrue();
    }

    @Test
    void grantee_canSpend_꺼지면_expense_불가() {
        Account a = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(Map.of(5L, new ViewerContext.GrantView(false, true)));

        assertThat(policy.usability(a, p).expense().ok()).isFalse();
    }

    @Test
    void grantee는_income과_transferSource가_불가하고_이유가_공유전용문구다() {
        Account a = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(Map.of(5L, new ViewerContext.GrantView(true, true)));

        AccountUsability u = policy.usability(a, p);
        assertThat(u.income().ok()).isFalse();
        assertThat(u.income().reason()).isEqualTo("공유받은 계좌에는 입금할 수 없어요.");
        assertThat(u.transferSource().ok()).isFalse();
        assertThat(u.transferSource().reason()).isEqualTo("공유받은 계좌에서는 이체할 수 없어요.");
    }

    /** [S3 B1, problems/21] grant(canSpend=false)뿐이어도 transferTarget은 G2로 별도 허용된다. */
    @Test
    void grantee_canSpend꺼져도_transferTarget은_G2로_가능() {
        Account a = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(Map.of(5L, new ViewerContext.GrantView(false, true)));

        AccountUsability u = policy.usability(a, p);
        assertThat(u.expense().ok()).isFalse();
        assertThat(u.income().ok()).isFalse();
        assertThat(u.transferSource().ok()).isFalse();
        assertThat(u.transferTarget().ok()).isTrue();
    }

    @Test
    void grant없는_계좌의_income_불가_이유는_일반문구다() {
        Account a = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView();

        assertThat(policy.usability(a, p).income().reason()).isEqualTo("이 계좌에는 수입을 기록할 수 없어요.");
    }

    // ---- [G2, architecture/25 §0] 부모→다른 부모 소유 계좌 이체 입금 허용 ----

    @Test
    void G2_부모가_다른_부모_소유_계좌로_이체입금_가능() {
        Account other = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(); // grant 없음

        assertThatCode(() -> policy.assertUsable(other, TransactionType.TRANSFER, false, p))
                .doesNotThrowAnyException();
    }

    @Test
    void G2_부모가_다른_부모_소유_계좌에서_이체출금은_여전히_불가() {
        Account other = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView(); // grant 없음

        assertThatThrownBy(() -> policy.assertUsable(other, TransactionType.TRANSFER, true, p))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_NOT_USABLE);
    }

    @Test
    void G2_계좌는_canSee밖이라도_목록에는_안나오지만_이체입금만_허용된다() {
        Account other = account(5L, AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView();

        assertThat(policy.canSee(other, p)).isFalse(); // 계좌 목록에는 노출 안 됨
        assertThatCode(() -> policy.assertUsable(other, TransactionType.TRANSFER, false, p))
                .doesNotThrowAnyException(); // 그래도 이체 입금은 허용
    }

    // ---- assertUsable ----

    @Test
    void assertUsable_위반시_ACCOUNT_NOT_USABLE_사유로_422() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView();

        assertThatThrownBy(() -> policy.assertUsable(a, TransactionType.EXPENSE, true, p))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_NOT_USABLE);
    }

    @Test
    void assertUsable_정상이면_예외없음() {
        Account a = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        ViewerContext p = parentView();

        assertThatCode(() -> policy.assertUsable(a, TransactionType.EXPENSE, true, p)).doesNotThrowAnyException();
    }

    // ---- assertCanCreate ----

    @Test
    void assertCanCreate_PERSON_본인() {
        ViewerContext p = parentView();
        assertThatCode(() -> policy.assertCanCreate(AccountOwnerType.PERSON, P, p)).doesNotThrowAnyException();
    }

    @Test
    void assertCanCreate_PERSON_부모가_자녀소유_생성() {
        ViewerContext p = parentView();
        assertThatCode(() -> policy.assertCanCreate(AccountOwnerType.PERSON, C, p)).doesNotThrowAnyException();
    }

    @Test
    void assertCanCreate_PERSON_자녀가_부모소유_생성_거부() {
        ViewerContext c = childView();
        assertThatThrownBy(() -> policy.assertCanCreate(AccountOwnerType.PERSON, P, c))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_NOT_ALLOWED);
    }

    @Test
    void assertCanCreate_FAMILY_자녀가_생성_거부() {
        ViewerContext c = childView();
        assertThatThrownBy(() -> policy.assertCanCreate(AccountOwnerType.FAMILY, null, c))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_NOT_ALLOWED);
    }

    // ---- assertVisibilityAllowed ----

    @Test
    void assertVisibilityAllowed_자녀_FAMILY_개인계좌_거부() {
        ViewerContext c = childView();
        Account personal = account(AccountOwnerType.PERSON, C, Visibility.PRIVATE, C);
        assertThatThrownBy(() -> policy.assertVisibilityAllowed(Visibility.FAMILY, personal, null, c))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.VISIBILITY_NOT_ALLOWED);
    }

    @Test
    void assertVisibilityAllowed_자녀_FAMILY_공용계좌_허용() {
        ViewerContext c = childView();
        Account family = account(AccountOwnerType.FAMILY, null, Visibility.FAMILY, P);
        assertThatCode(() -> policy.assertVisibilityAllowed(Visibility.FAMILY, family, null, c))
                .doesNotThrowAnyException();
    }

    @Test
    void assertVisibilityAllowed_부모는_항상_허용() {
        ViewerContext p = parentView();
        Account personal = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        assertThatCode(() -> policy.assertVisibilityAllowed(Visibility.FAMILY, personal, null, p))
                .doesNotThrowAnyException();
    }

    // ---- assertOwnerUnchanged ----

    @Test
    void assertOwnerUnchanged_동일하면_허용() {
        Account a = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        assertThatCode(() -> policy.assertOwnerUnchanged(a, AccountOwnerType.PERSON, P)).doesNotThrowAnyException();
    }

    @Test
    void assertOwnerUnchanged_ownerPersonId_변경시_거부() {
        Account a = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        assertThatThrownBy(() -> policy.assertOwnerUnchanged(a, AccountOwnerType.PERSON, P2))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_IMMUTABLE);
    }

    @Test
    void assertOwnerUnchanged_ownerType_변경시_거부() {
        Account a = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        assertThatThrownBy(() -> policy.assertOwnerUnchanged(a, AccountOwnerType.FAMILY, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_OWNER_IMMUTABLE);
    }

    @Test
    void assertOwnerUnchanged_FAMILY에서는_ownerPersonId_무시() {
        Account a = account(AccountOwnerType.FAMILY, null, Visibility.FAMILY, P);
        assertThatCode(() -> policy.assertOwnerUnchanged(a, AccountOwnerType.FAMILY, 999L))
                .doesNotThrowAnyException();
    }

    // ---- [S3] assertCanSetVisibleToGrantees ----

    @Test
    void assertCanSetVisibleToGrantees_부모_본인계좌_EXPENSE_허용() {
        Account own = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        ViewerContext p = parentView();
        assertThatCode(() -> policy.assertCanSetVisibleToGrantees(TransactionType.EXPENSE, own, p))
                .doesNotThrowAnyException();
    }

    @Test
    void assertCanSetVisibleToGrantees_자녀는_거부() {
        Account own = account(AccountOwnerType.PERSON, C, Visibility.PRIVATE, C);
        ViewerContext c = childView();
        assertThatThrownBy(() -> policy.assertCanSetVisibleToGrantees(TransactionType.EXPENSE, own, c))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.VISIBILITY_NOT_ALLOWED);
    }

    @Test
    void assertCanSetVisibleToGrantees_남의계좌는_거부() {
        Account others = account(AccountOwnerType.PERSON, P2, Visibility.PRIVATE, P2);
        ViewerContext p = parentView();
        assertThatThrownBy(() -> policy.assertCanSetVisibleToGrantees(TransactionType.EXPENSE, others, p))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.VISIBILITY_NOT_ALLOWED);
    }

    @Test
    void assertCanSetVisibleToGrantees_INCOME은_거부() {
        Account own = account(AccountOwnerType.PERSON, P, Visibility.PRIVATE, P);
        ViewerContext p = parentView();
        assertThatThrownBy(() -> policy.assertCanSetVisibleToGrantees(TransactionType.INCOME, own, p))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.VISIBILITY_NOT_ALLOWED);
    }
}
