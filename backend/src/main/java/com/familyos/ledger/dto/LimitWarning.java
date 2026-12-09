package com.familyos.ledger.dto;

import java.math.BigDecimal;

/**
 * 공유 계좌 월 한도 경고(S7, architecture/28 Z5). 저장은 막지 않는다 — 안내용.
 *
 * @param code      {@code "LIMIT_EXCEEDED"}(used &gt; limit) 또는 {@code "LIMIT_NEAR"}(used ≥ limit×80%).
 *                  둘 다 해당하면 EXCEEDED만 담는다.
 * @param limit     grant의 월 한도(원).
 * @param used      이번 저장분을 포함한 그 달 사용액(원).
 * @param remaining {@code limit - used}(음수면 초과분).
 * @param month     판정에 쓴 달("YYYY-MM", 계좌 소유자 timezone 기준).
 * @param accountId 대상 계좌.
 */
public record LimitWarning(
        String code,
        Long limit,
        BigDecimal used,
        BigDecimal remaining,
        String month,
        Long accountId
) {
    public static final String LIMIT_EXCEEDED = "LIMIT_EXCEEDED";
    public static final String LIMIT_NEAR = "LIMIT_NEAR";
}
