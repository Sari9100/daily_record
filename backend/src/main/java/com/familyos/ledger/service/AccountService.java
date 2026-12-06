package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.AccountRequest;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 계좌 관리.
 *
 * <p>visibility 는 PRIVATE/PARENTS/FAMILY 만(가계부는 SHARED_PERSONAL 미사용) — 위반 422.
 * 개인 계좌(PERSON)는 owner_person_id 필수+가족 구성원(alive) 검증, 공용 계좌(FAMILY)는 owner_person_id NULL.
 * 계좌 소유·사용·관리 권한 판정은 {@link LedgerAccessPolicy} 한 곳(architecture/15 §3).
 * 삭제는 soft-delete(과거 거래 FK 유지).
 */
@Service
@Transactional(readOnly = true)
public class AccountService {

    private final AccountRepository accountRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final LedgerAccessPolicy policy;
    private final SoftDeleteSupport softDeleteSupport;

    public AccountService(AccountRepository accountRepository,
                          FamilyMembershipRepository membershipRepository,
                          LedgerAccessPolicy policy,
                          SoftDeleteSupport softDeleteSupport) {
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.policy = policy;
        this.softDeleteSupport = softDeleteSupport;
    }

    public List<AccountResponse> list() {
        ViewerContext v = policy.viewer();
        return accountRepository.findVisible(v.familyId(), v.personId(), v.isParent(),
                        orSentinel(v.childPersonIds()), orSentinel(v.parentPersonIds()))
                .stream().map(a -> toResponse(a, v)).toList();
    }

    @Transactional
    public AccountResponse create(AccountRequest req) {
        ViewerContext v = policy.viewer();
        validateVisibility(req.visibility());
        Long ownerPersonId = resolveOwner(v.familyId(), req.ownerType(), req.ownerPersonId());
        policy.assertCanCreate(req.ownerType(), ownerPersonId, v);

        Account account = accountRepository.save(new Account(
                v.familyId(), req.name(), req.assetType(), req.ownerType(), ownerPersonId, req.visibility()));
        return toResponse(account, v);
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
        return toResponse(account, v);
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

    private Account load(Long id, Long familyId) {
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

    private AccountResponse toResponse(Account a, ViewerContext v) {
        return AccountResponse.of(a, policy.relation(a, v), policy.canManage(a, v), policy.usability(a, v));
    }

    /** 빈 IN 방지 센티널(-1L). */
    private static Set<Long> orSentinel(Set<Long> ids) {
        return ids.isEmpty() ? Set.of(-1L) : ids;
    }
}
