package com.familyos.ledger.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.TransactionType;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 거래 응답.
 *
 * <p>결제 계좌(source/target)는 <b>그 계좌를 볼 수 있는 사람에게만 노출</b>
 * (S2, {@code LedgerAccessPolicy.canSee} 기준) — 볼 수 없으면 null. tags 는 연결된 태그
 * 이름 목록(TransactionTag 조인, TransactionService 참고).
 */
public record TransactionResponse(
        Long id,
        TransactionType transactionType,
        BigDecimal amount,
        String currency,
        @Nullable CategoryRef category,
        @Nullable AccountRef sourceAccount,
        @Nullable AccountRef targetAccount,
        @Nullable Long subjectPersonId,
        Visibility visibility,
        SettlementStatus settlementStatus,
        Instant occurredAt,
        @Nullable String memo,
        @Nullable Long collectionId,
        List<String> tags,
        @Nullable Long createdBy,
        boolean canEdit
) {

    public record AccountRef(Long id, String name) {
    }

    public record CategoryRef(Long id, String name, @Nullable String icon) {
    }
}
