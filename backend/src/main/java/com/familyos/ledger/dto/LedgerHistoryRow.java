package com.familyos.ledger.dto;

import com.familyos.ledger.history.HistoryAction;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;

/** [S6 H15] GET /transactions/history 목록 — MyBatis 원시 행(이력 ⋈ 거래(삭제 포함) ⋈ 계좌). */
public record LedgerHistoryRow(
        Long historyId,
        Long transactionId,
        HistoryAction action,
        @Nullable Long changedByPersonId,
        @Nullable String changedByName,
        Instant changedAt,
        @Nullable String changedFields,
        @Nullable String memo,
        @Nullable String categoryName,
        BigDecimal amount,
        Instant occurredAt,
        boolean canRestore
) {
}
