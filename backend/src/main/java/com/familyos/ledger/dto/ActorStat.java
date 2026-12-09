package com.familyos.ledger.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

/** "누가 썼나"(S4) — basis 집합의 EXPENSE 를 작성자로 묶은 금액. 금액 내림차순. */
public record ActorStat(
        Long personId,
        @Nullable String name,
        BigDecimal amount
) {
}
