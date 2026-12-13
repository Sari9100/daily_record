package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.LedgerRejectReason;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.GrantRequest;
import com.familyos.ledger.dto.GrantUsage;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.notification.event.GrantChangedEvent;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 계좌 공유(grant) 생성·수정·해제(architecture/25 §3.3). 대상은 부모 소유 계좌만, 같은 가족의
 * alive 구성원(본인 제외)에게만. {@link AccountService} 에 위임해 응답({@code AccountResponse})을 만든다.
 */
@Service
@Transactional(readOnly = true)
public class AccountGrantService {

    private final AccountService accountService;
    private final AccountGrantRepository grantRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final LedgerAccessPolicy policy;
    private final SoftDeleteSupport softDeleteSupport;
    private final LedgerLimitService limitService;
    private final ApplicationEventPublisher eventPublisher;

    public AccountGrantService(AccountService accountService,
                               AccountGrantRepository grantRepository,
                               FamilyMembershipRepository membershipRepository,
                               LedgerAccessPolicy policy,
                               SoftDeleteSupport softDeleteSupport,
                               LedgerLimitService limitService,
                               ApplicationEventPublisher eventPublisher) {
        this.accountService = accountService;
        this.grantRepository = grantRepository;
        this.membershipRepository = membershipRepository;
        this.policy = policy;
        this.softDeleteSupport = softDeleteSupport;
        this.limitService = limitService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public AccountResponse put(Long accountId, Long granteePersonId, GrantRequest req) {
        ViewerContext v = policy.viewer();
        Account account = loadOwned(accountId, v);
        assertGrantableAccount(account, v);
        assertValidTarget(v.familyId(), granteePersonId, v.personId());

        if (!req.canSpend() && !req.canViewAll()) {
            grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(v.familyId(), accountId, granteePersonId)
                    .ifPresent(g -> {
                        softDeleteSupport.softDelete(g, grantRepository);
                        publishGrantChanged(v.familyId(), accountId, granteePersonId, GrantChangedEvent.Kind.REMOVED, v.personId());
                    });
        } else {
            AccountGrant existing = grantRepository
                    .findByFamilyIdAndAccountIdAndGranteePersonId(v.familyId(), accountId, granteePersonId)
                    .orElse(null);
            if (existing != null) {
                // [S5 N10] 값이 실제로 바뀌었을 때만 알림(같은 값으로 재-PUT은 0건).
                boolean changed = existing.isCanSpend() != req.canSpend()
                        || existing.isCanViewAll() != req.canViewAll()
                        || !java.util.Objects.equals(existing.getMonthlyLimit(), req.monthlyLimit());
                existing.update(req.canSpend(), req.canViewAll(), req.monthlyLimit());
                if (changed) {
                    publishGrantChanged(v.familyId(), accountId, granteePersonId, GrantChangedEvent.Kind.CHANGED, v.personId());
                }
            } else {
                grantRepository.save(new AccountGrant(v.familyId(), accountId, granteePersonId,
                        req.canSpend(), req.canViewAll(), req.monthlyLimit()));
                publishGrantChanged(v.familyId(), accountId, granteePersonId, GrantChangedEvent.Kind.ADDED, v.personId());
            }
        }
        return accountService.toResponseSingle(account, v);
    }

    @Transactional
    public AccountResponse delete(Long accountId, Long granteePersonId) {
        ViewerContext v = policy.viewer();
        Account account = loadOwned(accountId, v);
        AccountGrant grant = grantRepository
                .findByFamilyIdAndAccountIdAndGranteePersonId(v.familyId(), accountId, granteePersonId)
                .orElseThrow(() -> NotFoundException.of("공유", granteePersonId));
        softDeleteSupport.softDelete(grant, grantRepository);
        publishGrantChanged(v.familyId(), accountId, granteePersonId, GrantChangedEvent.Kind.REMOVED, v.personId());
        return accountService.toResponseSingle(account, v);
    }

    /** [S5 N10] 이벤트는 저장 뒤에만 발행 — 알림은 AFTER_COMMIT 리스너가 만든다(N3). */
    private void publishGrantChanged(Long familyId, Long accountId, Long granteePersonId,
                                     GrantChangedEvent.Kind kind, Long actorPersonId) {
        eventPublisher.publishEvent(new GrantChangedEvent(familyId, accountId, granteePersonId, kind, actorPersonId));
    }

    /**
     * [S7, architecture/28 §1.3] 월 한도 조회. 관리 권한(소유자·생성자·공용 계좌 부모)이 있으면 전체 grant,
     * 그 계좌의 grantee 면 본인 줄만, 그 밖에는 404(기존 계좌 접근 규칙과 같다).
     */
    @Transactional(readOnly = true)
    public List<GrantUsage> limits(Long accountId, @Nullable String month) {
        ViewerContext v = policy.viewer();
        Account account = accountService.load(accountId, v.familyId());
        boolean manager = policy.canSee(account, v) && policy.canManage(account, v);
        boolean grantee = v.isGrantee(accountId);
        if (!manager && !grantee) {
            throw NotFoundException.of("계좌", accountId);
        }
        YearMonth ym = parseMonth(month);
        List<GrantUsage> all = limitService.usage(accountId, ym);
        if (manager) {
            return all;
        }
        return all.stream().filter(g -> g.personId().equals(v.personId())).toList();
    }

    private @Nullable YearMonth parseMonth(@Nullable String month) {
        if (month == null || month.isBlank()) {
            return null; // LedgerLimitService 가 소유자 timezone 기준 이번 달로 기본값을 쓴다.
        }
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new BusinessException("month 는 YYYY-MM 형식이어야 합니다.");
        }
    }

    // ---- 내부 ----

    /**
     * 계좌를 볼 수 없거나 내가 소유자가 아니면 404(생성자 부모도 불가 — 자녀 계좌는 공유 대상이 아님).
     * FAMILY 계좌는 "소유자"가 없으므로 부모 전원을 일단 통과시키고, 뒤의 {@link #assertGrantableAccount}
     * 에서 422로 구분한다(개선 검토 11 §10 "자녀가 자기 계좌를 공유 시도 → 422"와 같은 축 — 자격은
     * 있으나 대상이 공유 불가능한 계좌라는 뜻. 반면 남의 PERSON 계좌·자녀 계좌의 창작자일 뿐인 경우는
     * 그 사람에게 아무 자격이 없으므로 404로 숨긴다).
     */
    private Account loadOwned(Long accountId, ViewerContext v) {
        Account account = accountService.load(accountId, v.familyId());
        boolean eligible = policy.isOwner(account, v)
                || (account.getOwnerType() == AccountOwnerType.FAMILY && v.isParent());
        if (!eligible) {
            throw NotFoundException.of("계좌", accountId);
        }
        return account;
    }

    /** 계좌가 FAMILY 이거나(공용은 공유 대상 아님) 소유자(=호출자)가 부모가 아니면 422. */
    private void assertGrantableAccount(Account account, ViewerContext v) {
        if (account.getOwnerType() != AccountOwnerType.PERSON || !v.isParent()) {
            throw BusinessException.withReason(LedgerRejectReason.GRANT_OWNER_NOT_PARENT,
                    "부모 소유 계좌만 공유할 수 있어요.");
        }
    }

    /** 대상이 같은 가족의 alive 구성원이 아니거나 본인이면 422. */
    private void assertValidTarget(Long familyId, Long granteePersonId, Long ownerPersonId) {
        boolean selfTarget = granteePersonId.equals(ownerPersonId);
        boolean notMember = !membershipRepository.existsByFamily_IdAndPerson_Id(familyId, granteePersonId);
        if (selfTarget || notMember) {
            throw BusinessException.withReason(LedgerRejectReason.GRANT_INVALID_TARGET,
                    "공유 대상을 다시 확인해 주세요.");
        }
    }
}
