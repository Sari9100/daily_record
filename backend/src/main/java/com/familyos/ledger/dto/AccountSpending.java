package com.familyos.ledger.dto;

import java.math.BigDecimal;

/** [UX-4] 계좌별 이번 달 지출(열람 규칙으로 거른 합계, W2) — 거래가 있는 계좌만 돌려준다. */
public record AccountSpending(
        Long accountId,
        BigDecimal expense
) {
}
