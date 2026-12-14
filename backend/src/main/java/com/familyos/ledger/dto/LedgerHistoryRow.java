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
        boolean canRestore,
        /** [UX-7 U7] 이력 1행의 전/후 스냅샷 JSON 원문(before_json/after_json) — 서비스가 계좌 이름을 가린 뒤 응답에 넣는다. */
        @Nullable String beforeJson,
        @Nullable String afterJson
) {
}
