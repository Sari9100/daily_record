package com.familyos.ledger.history.dto;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;

/** [S6 H14] GET /transactions/{id}/history 의 항목 하나. 시각 오름차순으로 반환한다. */
public record TransactionHistoryItemResponse(
        String action,
        @Nullable ChangedByRef changedBy,
        String changedVia,
        Instant changedAt,
        List<String> changedFields,
        @Nullable JsonNode before,
        @Nullable JsonNode after
) {
    public record ChangedByRef(Long personId, String name) {
    }
}
