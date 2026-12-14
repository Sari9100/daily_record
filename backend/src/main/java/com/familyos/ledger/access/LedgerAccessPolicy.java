package com.familyos.ledger.access;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.ledger.access.AccountUsability.Usable;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 가계부 계좌 권한 정책 (architecture/25 §3.2, 상위 architecture/15 §3).
 *
 * <ul>
 *   <li>열람: 공용 / 소유자 / 생성자 / 부모→자녀 소유 / [S3] grantee(공유받음)</li>
 *   <li>관리(수정·삭제): 소유자 / 생성자 / 공용 계좌는 부모 누구나</li>
 *   <li>사용: 공용 / 소유자 / [S3] can_spend grantee(지출만) / 부모→자녀 소유 이체입금 /
 *       [G2] 부모→다른 부모 소유 이체입금(canSee 와 무관하게 assertUsable 에서만 허용)</li>
 * </ul>
 * L1(레거시: 부모↔부모 PARENTS/FAMILY 개인계좌 자동 공유)은 S3 에서 grant 로 이관 후 제거했다.
 */
@Component
public class LedgerAccessPolicy {

    private final FamilyMembershipRepository membershipRepository;
    private final PersonSettingRepository settingRepository;
    private final AccountGrantRepository grantRepository;

    public LedgerAccessPolicy(FamilyMembershipRepository membershipRepository,
                              PersonSettingRepository settingRepository,
                              AccountGrantRepository grantRepository) {
        this.membershipRepository = membershipRepository;
        this.settingRepository = settingRepository;
        this.grantRepository = grantRepository;
    }

    /**
     * 현재 요청 사용자(FamilyContext)의 ViewerContext. 가족 구성원 1회 조회 + 자녀 공개설정(R3) + 내 grant(S3) 조회.
     *
     * <p>{@code isParent}만은 {@link #viewerFor}의 멤버십 스캔 결과가 아니라 {@link AuthUser#isParent()}
     * (JWT 클레임)를 그대로 쓴다 — 기존 동작을 한 글자도 바꾸지 않기 위해서다(N6 "동작 같음"). 로그인
     * 중 역할이 바뀌면 새 토큰을 받기 전까지는 이 값이 기준이라는 뜻이고, 이는 S5 이전부터 있던 동작이다.
     */
    public ViewerContext viewer() {
        AuthUser user = FamilyContext.require();
        ViewerContext v = viewerFor(user.familyId(), user.personId());
        return new ViewerContext(v.personId(), v.familyId(), user.isParent(),
                v.parentPersonIds(), v.childPersonIds(), v.openChildIds(), v.grantsByAccount());
    }

    /**
     * [S5, architecture/35 N6] 임의 personId 기준 ViewerContext. {@code FamilyContext}(요청 스레드) 밖 —
     * 예: 알림 리스너가 "받는 사람" 시점으로 {@code TransactionQueryMapper.findVisibleRow}를 호출할 때 —
     * 에서도 같은 마스킹·열람 판정을 쓸 수 있게 한다. {@code personId}에는 AuthUser가 없으므로 여기서는
     * {@code isParent}도 멤버십 스캔(해당 personId가 PARENT 역할 집합에 있는지)으로 판정한다 —
     * {@link #viewer()}는 그 결과에서 {@code isParent}만 AuthUser 클레임으로 바꿔치기해 돌려준다.
     */
    public ViewerContext viewerFor(Long familyId, Long personId) {
        Set<Long> parents = new HashSet<>();
        Set<Long> children = new HashSet<>();
        for (FamilyMembership m : membershipRepository.findAliveByFamilyIdFetchPerson(familyId)) {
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

        Map<Long, ViewerContext.GrantView> grants = new HashMap<>();
        for (AccountGrant g : grantRepository.findByFamilyIdAndGranteePersonId(familyId, personId)) {
            grants.put(g.getAccountId(), new ViewerContext.GrantView(g.isCanSpend(), g.isCanViewAll()));
        }

        boolean isParent = parents.contains(personId);
        return new ViewerContext(personId, familyId, isParent,
                Set.copyOf(parents), Set.copyOf(children), Set.copyOf(open), Map.copyOf(grants));
    }

    // ---- 열람·관리 ----

    public boolean canSee(Account a, ViewerContext v) {
        return isFamilyAccount(a)
                || isOwner(a, v)
                || isCreator(a, v)
                || isParentViewingChildAccount(a, v)
                || isGrantee(a, v);
    }

    public boolean canManage(Account a, ViewerContext v) {
        return isOwner(a, v) || isCreator(a, v) || (v.isParent() && isFamilyAccount(a));
    }

    /** 응답 표시용 관계. 우선순위 OWNER > FAMILY > CREATOR > CHILD_VIEW > GRANTEE. */
    public String relation(Account a, ViewerContext v) {
        if (isOwner(a, v)) return "OWNER";
        if (isFamilyAccount(a)) return "FAMILY";
        if (isCreator(a, v)) return "CREATOR";
        if (isParentViewingChildAccount(a, v)) return "CHILD_VIEW";
        if (isGrantee(a, v)) return "GRANTEE";
        return "NONE";
    }

    /** 소유자인가(공용 계좌는 소유자 개념이 없으므로 false — isFamilyAccount 로 별도 판정). grant API 권한 검사에도 쓴다. */
    public boolean isOwner(Account a, ViewerContext v) {
        return a.getOwnerType() == AccountOwnerType.PERSON && v.personId().equals(a.getOwnerPersonId());
    }

    // ---- [S6, architecture/36 H2·H3] 거래 수정·삭제 권한 — "수정자 역할" ----

    /** 거래 수정·삭제·복원 권한의 역할. {@code canManage}와 달리 생성자(creator) 조건이 없다(H2). */
    public enum EditRole { AUTHOR, OWNER }

    /**
     * {@link Account} 엔티티 없이 계좌의 소유 정보만 담는 가벼운 값 — 복원(H11) 흐름은 삭제된 계좌까지
     * MyBatis 원시 SQL로 조회하므로 JPA {@link Account} 엔티티가 없을 수 있다. 실 엔티티가 있으면
     * {@link #of(Account)}로, MyBatis 행에서는 직접 생성해서 쓴다.
     */
    public record AccountOwnerInfo(AccountOwnerType ownerType, @Nullable Long ownerPersonId) {
        public static @Nullable AccountOwnerInfo of(@Nullable Account a) {
            return a == null ? null : new AccountOwnerInfo(a.getOwnerType(), a.getOwnerPersonId());
        }
    }

    /**
     * [H2] 수정·삭제 권한 = "수정자 역할": {@code AUTHOR}(작성자 본인) 또는 {@code OWNER}(출금·입금
     * 계좌 중 하나가 내 소유이거나, 공용 계좌이고 내가 부모). 생성자(creator) 조건은 넣지 않는다(11
     * §3.1 — 부모가 생성만 해준 자녀 계좌는 수정 권한을 주지 않는다). 둘 다 아니면 {@code null}
     * (호출부가 404로 숨긴다). 계좌가 소유자 판정 시점에 이미 삭제됐어도(H11 복원 흐름) 소유 정보만
     * 있으면 그대로 판정한다 — alive 여부는 이 메서드의 책임이 아니다.
     */
    public @Nullable EditRole editRole(@Nullable Long createdBy, @Nullable AccountOwnerInfo source,
                                       @Nullable AccountOwnerInfo target, ViewerContext v) {
        if (createdBy != null && v.personId().equals(createdBy)) {
            return EditRole.AUTHOR;
        }
        boolean owner = isOwnerOrFamilyParent(source, v) || isOwnerOrFamilyParent(target, v);
        return owner ? EditRole.OWNER : null;
    }

    private static boolean isOwnerOrFamilyParent(@Nullable AccountOwnerInfo info, ViewerContext v) {
        if (info == null) {
            return false;
        }
        if (info.ownerType() == AccountOwnerType.FAMILY) {
            return v.isParent();
        }
        return info.ownerType() == AccountOwnerType.PERSON && v.personId().equals(info.ownerPersonId());
    }

    // ---- 사용 ----

    public AccountUsability usability(Account a, ViewerContext v) {
        boolean owner = isFamilyAccount(a) || isOwner(a, v);
        ViewerContext.GrantView grant = v.grantFor(a.getId());
        boolean isGranteeAccount = grant != null;
        boolean canSpendGrant = isGranteeAccount && grant.canSpend();

        boolean expense = owner || canSpendGrant;
        boolean income = owner;
        boolean transferSource = owner;
        boolean transferTarget = owner || isParentViewingChildAccount(a, v) || isParentToOtherParentOwnedAccount(a, v);

        return new AccountUsability(
                expense ? Usable.yes() : Usable.no("이 계좌는 지출에 쓸 수 없어요."),
                income ? Usable.yes()
                        : Usable.no(isGranteeAccount ? "공유받은 계좌에는 입금할 수 없어요." : "이 계좌에는 수입을 기록할 수 없어요."),
                transferSource ? Usable.yes()
                        : Usable.no(isGranteeAccount ? "공유받은 계좌에서는 이체할 수 없어요." : "이 계좌에서는 이체할 수 없어요."),
                transferTarget ? Usable.yes() : Usable.no("이 계좌로는 이체할 수 없어요."));
    }

    /**
     * 거래의 한쪽 계좌 사용 가능 검증. 볼 수 없는 계좌도 같은 사유(존재 여부를 드러내지 않음).
     *
     * <p>[G2] 부모→다른 부모 소유 계좌로의 이체 입금은 {@code canSee} 밖(계좌 목록에는 안 나옴)이라도
     * 허용한다 — 배우자에게 보내는 이체를 막지 않기 위한 예외(architecture/25 §0 G2).
     */
    public void assertUsable(Account a, TransactionType type, boolean sourceSide, ViewerContext v) {
        if (type == TransactionType.TRANSFER && !sourceSide && isParentToOtherParentOwnedAccount(a, v)) {
            return; // G2
        }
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

    /**
     * {@code visibleToGrantees} 지정 가능 여부(architecture/25 §3.5): 작성자가 부모, 유형이
     * EXPENSE/TRANSFER, 출금 계좌가 PERSON이고 소유자가 나(작성자)일 때만.
     */
    public void assertCanSetVisibleToGrantees(TransactionType type, @Nullable Account source, ViewerContext v) {
        boolean allowed = v.isParent()
                && (type == TransactionType.EXPENSE || type == TransactionType.TRANSFER)
                && source != null && isOwner(source, v);
        if (!allowed) {
            throw BusinessException.withReason(LedgerRejectReason.VISIBILITY_NOT_ALLOWED,
                    "공유받은 사람에게 보이기는 본인 소유 계좌에서 쓴 지출·이체에만 쓸 수 있어요.");
        }
    }

    // ---- 내부 판정 ----

    private static boolean isFamilyAccount(Account a) {
        return a.getOwnerType() == AccountOwnerType.FAMILY;
    }

    private static boolean isCreator(Account a, ViewerContext v) {
        return v.personId().equals(a.getCreatedBy());
    }

    private static boolean isParentViewingChildAccount(Account a, ViewerContext v) {
        return v.isParent() && a.getOwnerType() == AccountOwnerType.PERSON && v.isChildPerson(a.getOwnerPersonId());
    }

    private static boolean isGrantee(Account a, ViewerContext v) {
        return v.isGrantee(a.getId());
    }

    /** [G2] me가 부모이고 계좌 소유자가 "나 아닌 다른 부모"인 PERSON 계좌. canSee 판정에는 쓰지 않는다. */
    private static boolean isParentToOtherParentOwnedAccount(Account a, ViewerContext v) {
        return v.isParent()
                && a.getOwnerType() == AccountOwnerType.PERSON
                && a.getOwnerPersonId() != null
                && !a.getOwnerPersonId().equals(v.personId())
                && v.isParentPerson(a.getOwnerPersonId());
    }
}
