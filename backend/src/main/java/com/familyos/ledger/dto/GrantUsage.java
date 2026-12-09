package com.familyos.ledger.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

/** {@code GET /accounts/{id}/limits} 응답 1줄(S7, architecture/28 §1.3). */
public record GrantUsage(
        Long personId,
        @Nullable String name,
        @Nullable Long limit,
        BigDecimal used,
        @Nullable BigDecimal remaining,
        String month
) {
}
