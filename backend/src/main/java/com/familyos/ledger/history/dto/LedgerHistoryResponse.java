package com.familyos.ledger.history.dto;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * [S6 H15] GET /transactions/history 목록 행.
 *
 * <p>[UX-7 U7] {@code before}·{@code after}는 단건 이력({@link TransactionHistoryItemResponse})과 같은
 * 계좌 이름 가림({@code TransactionHistoryService.readJsonMasked})을 거친 스냅샷 — UPDATE 행에서 바뀐
 * 필드의 전/후 값을 그리는 데 쓴다(CREATE/DELETE/RESTORE는 한쪽이 null).
 */
public record LedgerHistoryResponse(
        Long historyId,
        Long transactionId,
        String action,
        @Nullable ChangedByRef changedBy,
        Instant changedAt,
        List<String> changedFields,
        Summary summary,
        boolean canRestore,
        @Nullable JsonNode before,
        @Nullable JsonNode after
) {
    public record ChangedByRef(Long personId, String name) {
    }

    public record Summary(@Nullable String memo, @Nullable String categoryName, BigDecimal amount, Instant occurredAt) {
    }
}
