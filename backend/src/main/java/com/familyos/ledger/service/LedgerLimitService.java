package com.familyos.ledger.service;

import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.dto.GrantUsage;
import com.familyos.ledger.dto.LimitWarning;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 공유 계좌 월 한도 경고(S7, architecture/28). 한도는 "공유받은 사람이 그 계좌로 쓴 지출"에만 걸린다 —
 * 소유자·공용 계좌·부모가 직접 쓴 거래는 grant가 없어 자동으로 빠진다(§1.1). 저장은 절대 막지 않는다.
 */
@Service
@Transactional(readOnly = true)
public class LedgerLimitService {

    private static final String DEFAULT_ZONE = "Asia/Seoul";

    private final AccountGrantRepository grantRepository;
    private final AccountRepository accountRepository;
    private final PersonRepository personRepository;
    private final TransactionRepository transactionRepository;

    public LedgerLimitService(AccountGrantRepository grantRepository, AccountRepository accountRepository,
                              PersonRepository personRepository, TransactionRepository transactionRepository) {
        this.grantRepository = grantRepository;
        this.accountRepository = accountRepository;
        this.personRepository = personRepository;
        this.transactionRepository = transactionRepository;
    }

    /**
     * 저장된(flush 된) 거래 하나를 한도 기준으로 판정한다. EXPENSE·출금계좌 있음·작성자 grant 있음·
     * 그 grant의 monthlyLimit not null 일 때만 계산한다(§1.1). 그 외는 빈 값.
     */
    public Optional<LimitWarning> evaluate(Transaction tx, Long writerPersonId) {
        if (tx.getTransactionType() != TransactionType.EXPENSE || tx.getSourceAccountId() == null) {
            return Optional.empty();
        }
        Long accountId = tx.getSourceAccountId();
        AccountGrant grant = grantRepository
                .findByFamilyIdAndAccountIdAndGranteePersonId(tx.getFamilyId(), accountId, writerPersonId)
                .orElse(null);
        if (grant == null || grant.getMonthlyLimit() == null) {
            return Optional.empty();
        }
        Account account = accountRepository.findByIdAndFamilyId(accountId, tx.getFamilyId())
                .orElseThrow(() -> NotFoundException.of("계좌", accountId));

        ZoneId zone = resolveZone(account.getOwnerPersonId());
        YearMonth ym = YearMonth.from(tx.getOccurredAt().atZone(zone));
        Instant from = monthStart(ym, zone);
        Instant to = monthStart(ym.plusMonths(1), zone);

        BigDecimal used = transactionRepository.sumGranteeExpense(tx.getFamilyId(), accountId, writerPersonId, from, to);
        return judge(grant.getMonthlyLimit(), used, ym.toString(), accountId);
    }

    /** {@code GET /accounts/{id}/limits} 용 — grant마다 한 줄. 한도 없는 grant도 포함(limit/remaining=null). */
    public List<GrantUsage> usage(Long accountId, @Nullable YearMonth month) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> NotFoundException.of("계좌", accountId));
        ZoneId zone = resolveZone(account.getOwnerPersonId());
        YearMonth ym = month != null ? month : YearMonth.now(zone);
        Instant from = monthStart(ym, zone);
        Instant to = monthStart(ym.plusMonths(1), zone);

        List<AccountGrant> grants = grantRepository.findByFamilyIdAndAccountIdIn(account.getFamilyId(), List.of(accountId));
        List<GrantUsage> result = new ArrayList<>();
        for (AccountGrant g : grants) {
            BigDecimal used = transactionRepository.sumGranteeExpense(
                    account.getFamilyId(), accountId, g.getGranteePersonId(), from, to);
            Long limit = g.getMonthlyLimit();
            BigDecimal remaining = limit == null ? null : BigDecimal.valueOf(limit).subtract(used);
            String name = personRepository.findById(g.getGranteePersonId()).map(Person::getName).orElse(null);
            result.add(new GrantUsage(g.getGranteePersonId(), name, limit, used, remaining, ym.toString()));
        }
        return result;
    }

    /** Z5: used > limit → EXCEEDED, used ≥ limit×80% → NEAR(둘 다면 EXCEEDED만), 그 외 빈 값. */
    private Optional<LimitWarning> judge(Long limit, BigDecimal used, String month, Long accountId) {
        BigDecimal limitBd = BigDecimal.valueOf(limit);
        BigDecimal remaining = limitBd.subtract(used);
        String code;
        if (used.compareTo(limitBd) > 0) {
            code = LimitWarning.LIMIT_EXCEEDED;
        } else if (used.multiply(BigDecimal.valueOf(100)).compareTo(limitBd.multiply(BigDecimal.valueOf(80))) >= 0) {
            code = LimitWarning.LIMIT_NEAR;
        } else {
            return Optional.empty();
        }
        return Optional.of(new LimitWarning(code, limit, used, remaining, month, accountId));
    }

    private ZoneId resolveZone(@Nullable Long ownerPersonId) {
        if (ownerPersonId == null) {
            return ZoneId.of(DEFAULT_ZONE);
        }
        return personRepository.findById(ownerPersonId)
                .map(p -> ZoneId.of(p.getTimezone()))
                .orElse(ZoneId.of(DEFAULT_ZONE));
    }

    private Instant monthStart(YearMonth ym, ZoneId zone) {
        return ym.atDay(1).atStartOfDay(zone).toInstant();
    }
}
