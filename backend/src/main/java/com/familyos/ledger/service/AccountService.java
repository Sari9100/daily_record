package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.AccountRequest;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 계좌 관리.
 *
 * <p>visibility 는 PRIVATE/PARENTS/FAMILY 만(가계부는 SHARED_PERSONAL 미사용) — 위반 422.
 * 개인 계좌(PERSON)는 owner_person_id 필수+가족 구성원(alive) 검증, 공용 계좌(FAMILY)는 owner_person_id NULL.
 * 계좌 소유·사용·관리 권한 판정은 {@link LedgerAccessPolicy} 한 곳(architecture/15 §3, 25 §3.2).
 * 삭제는 soft-delete(과거 거래 FK 유지). visibility 는 S3 이관 후 표시용 메타데이터(architecture/25 G7) —
 * 새 계좌 생성 화면 입력에서는 빠지지만 API 필드는 호환을 위해 유지한다.
 */
@Service
@Transactional(readOnly = true)
public class AccountService {

    private final AccountRepository accountRepository;
    private final AccountGrantRepository grantRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final LedgerAccessPolicy policy;
    private final SoftDeleteSupport softDeleteSupport;

    public AccountService(AccountRepository accountRepository,
                          AccountGrantRepository grantRepository,
                          FamilyMembershipRepository membershipRepository,
                          LedgerAccessPolicy policy,
                          SoftDeleteSupport softDeleteSupport) {
        this.accountRepository = accountRepository;
        this.grantRepository = grantRepository;
        this.membershipRepository = membershipRepository;
        this.policy = policy;
        this.softDeleteSupport = softDeleteSupport;
    }

    /** 목록. 소유 계좌의 공유 목록(grants)은 쿼리 1회로 모아 N+1을 피한다(architecture/25 §3.3). */
    public List<AccountResponse> list() {
        ViewerContext v = policy.viewer();
        List<Account> accounts = accountRepository.findVisible(
                v.familyId(), v.personId(), v.isParent(), orSentinel(v.childPersonIds()));

        List<Long> ownedIds = accounts.stream()
                .filter(a -> policy.isOwner(a, v))
                .map(Account::getId)
                .toList();
        Map<Long, List<AccountResponse.GrantResponse>> grantsByAccountId = ownedIds.isEmpty() ? Map.of()
                : grantRepository.findByFamilyIdAndAccountIdIn(v.familyId(), ownedIds).stream()
                    .collect(Collectors.groupingBy(AccountGrant::getAccountId,
                            Collectors.mapping(AccountService::toGrantResponse, Collectors.toList())));

        // [S7] 내가 grantee 인 계좌들의 monthlyLimit — 쿼리 1회로 모은다(N+1 방지, architecture/28 §1.4).
        Map<Long, AccountGrant> myGrantByAccountId = grantRepository.findByFamilyIdAndGranteePersonId(v.familyId(), v.personId())
                .stream().collect(Collectors.toMap(AccountGrant::getAccountId, g -> g));

        return accounts.stream().map(a -> toResponse(a, v, grantsByAccountId, myGrantByAccountId)).toList();
    }

    @Transactional
    public AccountResponse create(AccountRequest req) {
        ViewerContext v = policy.viewer();
        validateVisibility(req.visibility());
        Long ownerPersonId = resolveOwner(v.familyId(), req.ownerType(), req.ownerPersonId());
        policy.assertCanCreate(req.ownerType(), ownerPersonId, v);

        Account account = accountRepository.save(new Account(
                v.familyId(), req.name(), req.assetType(), req.ownerType(), ownerPersonId, req.visibility()));
        return toResponseSingle(account, v);
    }

    @Transactional
    public AccountResponse update(Long id, AccountRequest req) {
        ViewerContext v = policy.viewer();
        Account account = load(id, v.familyId());
        if (!policy.canSee(account, v) || !policy.canManage(account, v)) {
            throw NotFoundException.of("계좌", id); // 권한 위반은 404
        }

        validateVisibility(req.visibility());
        policy.assertOwnerUnchanged(account, req.ownerType(), req.ownerPersonId());
        account.update(req.name(), req.assetType(), account.getOwnerType(), account.getOwnerPersonId(), req.visibility());
        return toResponseSingle(account, v);
    }

    @Transactional
    public void delete(Long id) {
        ViewerContext v = policy.viewer();
        Account account = load(id, v.familyId());
        if (!policy.canSee(account, v) || !policy.canManage(account, v)) {
            throw NotFoundException.of("계좌", id); // 권한 위반은 404
        }
        softDeleteSupport.softDelete(account, accountRepository); // deleted_by set + soft-delete
    }

    // ---- 내부 ----

    Account load(Long id, Long familyId) {
        return accountRepository.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> NotFoundException.of("계좌", id));
    }

    private void validateVisibility(Visibility visibility) {
        if (visibility == Visibility.SHARED_PERSONAL) {
            throw new BusinessException("가계부 계좌는 SHARED_PERSONAL 을 사용할 수 없습니다.");
        }
    }

    /** ownerType 규칙 + 개인 계좌 소유자 alive(가족 구성원) 검증. */
    private Long resolveOwner(Long familyId, AccountOwnerType ownerType, Long ownerPersonId) {
        if (ownerType == AccountOwnerType.FAMILY) {
            return null; // 공용 계좌는 소유자 없음
        }
        // PERSON
        if (ownerPersonId == null) {
            throw new BusinessException("개인 계좌는 ownerPersonId 가 필요합니다.");
        }
        if (!membershipRepository.existsByFamily_IdAndPerson_Id(familyId, ownerPersonId)) {
            throw new BusinessException("소유자는 현재 가족의 구성원(유효)이어야 합니다.");
        }
        return ownerPersonId;
    }

    /** 목록(list) 전용 — 미리 모은 grantsByAccountId/myGrantByAccountId 맵을 쓴다(N+1 방지). */
    private AccountResponse toResponse(Account a, ViewerContext v,
                                       Map<Long, List<AccountResponse.GrantResponse>> grantsByAccountId,
                                       Map<Long, AccountGrant> myGrantByAccountId) {
        List<AccountResponse.GrantResponse> grants = policy.isOwner(a, v)
                ? grantsByAccountId.getOrDefault(a.getId(), List.of()) : null;
        return AccountResponse.of(a, policy.relation(a, v), policy.canManage(a, v), policy.usability(a, v),
                grants, toMyGrant(a, v, myGrantByAccountId));
    }

    /** 생성·수정·공유 변경 직후처럼 계좌 1건만 응답할 때 — grants/myGrant 는 그 자리에서 조회(단건이라 N+1 우려 없음). */
    AccountResponse toResponseSingle(Account a, ViewerContext v) {
        List<AccountResponse.GrantResponse> grants = policy.isOwner(a, v)
                ? grantRepository.findByFamilyIdAndAccountIdIn(v.familyId(), List.of(a.getId())).stream()
                    .map(AccountService::toGrantResponse).toList()
                : null;
        Map<Long, AccountGrant> myGrantByAccountId = grantRepository
                .findByFamilyIdAndAccountIdAndGranteePersonId(v.familyId(), a.getId(), v.personId())
                .map(g -> Map.of(a.getId(), g)).orElse(Map.of());
        return AccountResponse.of(a, policy.relation(a, v), policy.canManage(a, v), policy.usability(a, v),
                grants, toMyGrant(a, v, myGrantByAccountId));
    }

    /** [S7] canSpend/canViewAll 은 ViewerContext(GrantView), monthlyLimit 은 별도로 모은 grant 맵에서 읽는다. */
    private AccountResponse.@Nullable MyGrant toMyGrant(Account a, ViewerContext v, Map<Long, AccountGrant> myGrantByAccountId) {
        ViewerContext.GrantView g = v.grantFor(a.getId());
        if (g == null) {
            return null;
        }
        AccountGrant grant = myGrantByAccountId.get(a.getId());
        return new AccountResponse.MyGrant(g.canSpend(), g.canViewAll(), grant == null ? null : grant.getMonthlyLimit());
    }

    private static AccountResponse.GrantResponse toGrantResponse(AccountGrant g) {
        return new AccountResponse.GrantResponse(g.getGranteePersonId(), g.isCanSpend(), g.isCanViewAll(), g.getMonthlyLimit());
    }

    /** 빈 IN 방지 센티널(-1L). */
    private static Set<Long> orSentinel(Set<Long> ids) {
        return ids.isEmpty() ? Set.of(-1L) : ids;
    }
}
