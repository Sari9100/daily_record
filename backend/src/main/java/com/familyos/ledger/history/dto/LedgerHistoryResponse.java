package com.familyos.ledger.history.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** [S6 H15] GET /transactions/history 목록 행. */
public record LedgerHistoryResponse(
        Long historyId,
        Long transactionId,
        String action,
        @Nullable ChangedByRef changedBy,
        Instant changedAt,
        List<String> changedFields,
        Summary summary,
        boolean canRestore
) {
    public record ChangedByRef(Long personId, String name) {
    }

    public record Summary(@Nullable String memo, @Nullable String categoryName, BigDecimal amount, Instant occurredAt) {
    }
}
