package com.familyos.ledger.access;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.ledger.access.AccountUsability.Usable;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 가계부 계좌 권한 정책 (architecture/15 §3).
 *
 * <ul>
 *   <li>열람: 공용 / 소유자 / 생성자 / 부모→자녀 소유 / [L1 레거시] 부모→다른 부모의 PARENTS·FAMILY 개인 계좌</li>
 *   <li>관리(수정·삭제): 소유자 / 생성자 / 공용 계좌는 부모 누구나</li>
 *   <li>사용: 공용 / 소유자 / [L1] + 이체 입금은 부모→자녀 소유 계좌 허용</li>
 * </ul>
 * L1 은 S3 에서 grant 로 이관 후 제거한다(isLegacyShared 를 지우면 됨).
 */
@Component
public class LedgerAccessPolicy {

    private final FamilyMembershipRepository membershipRepository;
    private final PersonSettingRepository settingRepository;

    public LedgerAccessPolicy(FamilyMembershipRepository membershipRepository,
                              PersonSettingRepository settingRepository) {
        this.membershipRepository = membershipRepository;
        this.settingRepository = settingRepository;
    }

    /** 현재 요청 사용자(FamilyContext)의 ViewerContext. 가족 구성원 1회 조회 + 자녀 공개설정(R3) 조회. */
    public ViewerContext viewer() {
        AuthUser user = FamilyContext.require();
        Set<Long> parents = new HashSet<>();
        Set<Long> children = new HashSet<>();
        for (FamilyMembership m : membershipRepository.findAliveByFamilyIdFetchPerson(user.familyId())) {
            Long pid = m.getPerson().getId();
            if (m.getRole() == FamilyRole.PARENT) {
                parents.add(pid);
            } else {
                children.add(pid);
            }
        }
        Set<Long> closed = children.isEmpty() ? Set.of()
                : settingRepository.findByPersonIdIn(children).stream()
                    .filter(s -> !s.isShareLedgerWithParents())
                    .map(PersonSetting::getPersonId)
                    .collect(Collectors.toSet());
        Set<Long> open = children.stream().filter(c -> !closed.contains(c)).collect(Collectors.toSet());
        return new ViewerContext(user.personId(), user.familyId(), user.isParent(),
                Set.copyOf(parents), Set.copyOf(children), Set.copyOf(open));
    }

    // ---- 열람·관리 ----

    public boolean canSee(Account a, ViewerContext v) {
        return isFamilyAccount(a)
                || isOwner(a, v)
                || isCreator(a, v)
                || isParentViewingChildAccount(a, v)
                || isLegacyShared(a, v);
    }

    public boolean canManage(Account a, ViewerContext v) {
        return isOwner(a, v) || isCreator(a, v) || (v.isParent() && isFamilyAccount(a));
    }

    /** 응답 표시용 관계. 우선순위 OWNER > FAMILY > CREATOR > CHILD_VIEW > LEGACY_SHARED. */
    public String relation(Account a, ViewerContext v) {
        if (isOwner(a, v)) return "OWNER";
        if (isFamilyAccount(a)) return "FAMILY";
        if (isCreator(a, v)) return "CREATOR";
        if (isParentViewingChildAccount(a, v)) return "CHILD_VIEW";
        if (isLegacyShared(a, v)) return "LEGACY_SHARED";
        return "NONE";
    }

    // ---- 사용 ----

    public AccountUsability usability(Account a, ViewerContext v) {
        boolean base = isFamilyAccount(a) || isOwner(a, v) || isLegacyShared(a, v);
        boolean transferTarget = base || isParentViewingChildAccount(a, v);
        return new AccountUsability(
                base ? Usable.yes() : Usable.no("이 계좌는 지출에 쓸 수 없어요."),
                base ? Usable.yes() : Usable.no("이 계좌에는 수입을 기록할 수 없어요."),
                base ? Usable.yes() : Usable.no("이 계좌에서는 이체할 수 없어요."),
                transferTarget ? Usable.yes() : Usable.no("이 계좌로는 이체할 수 없어요."));
    }

    /** 거래의 한쪽 계좌 사용 가능 검증. 볼 수 없는 계좌도 같은 사유(존재 여부를 드러내지 않음). */
    public void assertUsable(Account a, TransactionType type, boolean sourceSide, ViewerContext v) {
        AccountUsability u = usability(a, v);
        Usable target = switch (type) {
            case EXPENSE -> u.expense();
            case INCOME -> u.income();
            case TRANSFER -> sourceSide ? u.transferSource() : u.transferTarget();
        };
        if (!canSee(a, v) || !target.ok()) {
            throw BusinessException.withReason(LedgerRejectReason.ACCOUNT_NOT_USABLE,
                    target.ok() ? "이 계좌는 사용할 수 없어요." : Objects.requireNonNull(target.reason()));
        }
    }

    // ---- 생성·수정 ----

    public void assertCanCreate(AccountOwnerType ownerType, @Nullable Long ownerPersonId, ViewerContext v) {
        boolean allowed = switch (ownerType) {
            case FAMILY -> v.isParent();
            case PERSON -> ownerPersonId != null
                    && (ownerPersonId.equals(v.personId()) || (v.isParent() && v.isChildPerson(ownerPersonId)));
        };
        if (!allowed) {
            throw BusinessException.withReason(LedgerRejectReason.ACCOUNT_OWNER_NOT_ALLOWED,
                    ownerType == AccountOwnerType.FAMILY
                            ? "가족 공용 계좌는 부모만 만들 수 있어요."
                            : "본인 계좌 또는 (부모라면) 자녀 계좌만 만들 수 있어요.");
        }
    }

    public void assertOwnerUnchanged(Account a, AccountOwnerType ownerType, @Nullable Long ownerPersonId) {
        Long requestedOwner = ownerType == AccountOwnerType.FAMILY ? null : ownerPersonId;
        if (a.getOwnerType() != ownerType || !Objects.equals(a.getOwnerPersonId(), requestedOwner)) {
            throw BusinessException.withReason(LedgerRejectReason.ACCOUNT_OWNER_IMMUTABLE,
                    "계좌 소유자는 바꿀 수 없어요. 새 계좌를 만들어 이체해 주세요.");
        }
    }

    /**
     * 자녀는 거래를 FAMILY 로 공개할 수 없다 — 관련 계좌가 모두 공용 계좌인 경우만 예외(11번 §3.4).
     * 현재 자녀 계정은 없지만 규칙을 미리 둔다.
     */
    public void assertVisibilityAllowed(Visibility visibility, @Nullable Account source,
                                        @Nullable Account target, ViewerContext v) {
        if (v.isParent() || visibility != Visibility.FAMILY) {
            return;
        }
        boolean allFamilyAccounts = (source == null || isFamilyAccount(source))
                && (target == null || isFamilyAccount(target))
                && (source != null || target != null);
        if (!allFamilyAccounts) {
            throw BusinessException.withReason(LedgerRejectReason.VISIBILITY_NOT_ALLOWED,
                    "가족 모두 공개는 가족 공용 계좌 거래에만 쓸 수 있어요.");
        }
    }

    // ---- 내부 판정 ----

    private static boolean isFamilyAccount(Account a) {
        return a.getOwnerType() == AccountOwnerType.FAMILY;
    }

    private static boolean isOwner(Account a, ViewerContext v) {
        return a.getOwnerType() == AccountOwnerType.PERSON && v.personId().equals(a.getOwnerPersonId());
    }

    private static boolean isCreator(Account a, ViewerContext v) {
        return v.personId().equals(a.getCreatedBy());
    }

    private static boolean isParentViewingChildAccount(Account a, ViewerContext v) {
        return v.isParent() && a.getOwnerType() == AccountOwnerType.PERSON && v.isChildPerson(a.getOwnerPersonId());
    }

    /** [L1 레거시, S3 에서 제거] 부모가 다른 부모 소유의 PARENTS/FAMILY 개인 계좌를 보고·쓴다. */
    private static boolean isLegacyShared(Account a, ViewerContext v) {
        return v.isParent()
                && a.getOwnerType() == AccountOwnerType.PERSON
                && !v.personId().equals(a.getOwnerPersonId())
                && v.isParentPerson(a.getOwnerPersonId())
                && (a.getVisibility() == Visibility.PARENTS || a.getVisibility() == Visibility.FAMILY);
    }
}
