package com.familyos.ledger.access;

import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * LedgerAccessPolicy 매트릭스 검증 (architecture/16 §8-T1).
 * canSee/canManage/usability 는 ViewerContext 를 직접 구성해 순수 단위로 검증한다(DB 접근 없음).
 */
@ExtendWith(MockitoExtension.class)
class LedgerAccessPolicyTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long P = 100L;  // 부모 me
    private static final Long P2 = 200L; // 다른 부모
    private static final Long C = 300L;  // 자녀

    @Mock FamilyMembershipRepository membershipRepository;

    private final LedgerAccessPolicy policy = newPolicy();

    private LedgerAccessPolicy newPolicy() {
        return new LedgerAccessPolicy(membershipRepository);
    }

    private static ViewerContext parentView() {
        return new ViewerContext(P, FAMILY_ID, true, Set.of(P, P2), Set.of(C));
    }

    private static ViewerContext childView() {
        return new ViewerContext(C, FAMILY_ID, false, Set.of(P, P2), Set.of(C));
    }

    private static Account account(AccountOwnerType ownerType, Long ownerPersonId, Visibility visibility, Long createdBy) {
        Account a = new Account(FAMILY_ID, "계좌", AssetType.BANK, ownerType, ownerPersonId, visibility);
        ReflectionTestUtils.setField(a, "id", 1L);
        ReflectionTestUtils.setField(a, "createdBy", createdBy);
        return a;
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
        assertThat(policy.usability(a, p).transferTarget().ok()).isFalse();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
    }

    @Test
    void P2_소유_PARENTS_레거시() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.PARENTS, P2);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isFalse();
        assertThat(policy.usability(a, p).expense().ok()).isTrue();
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
    }

    @Test
    void P2_소유_FAMILY_레거시() {
        Account a = account(AccountOwnerType.PERSON, P2, Visibility.FAMILY, P2);
        ViewerContext p = parentView();
        ViewerContext c = childView();

        assertThat(policy.canSee(a, p)).isTrue();
        assertThat(policy.canManage(a, p)).isFalse();
        assertThat(policy.usability(a, p).expense().ok()).isTrue();
        assertThat(policy.usability(a, p).transferTarget().ok()).isTrue();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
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
        assertThat(policy.usability(a, p).transferTarget().ok()).isFalse();
        assertThat(policy.canSee(a, c)).isFalse();
        assertThat(policy.usability(a, c).expense().ok()).isFalse();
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
}
