package com.familyos.ledger.dto;

import java.math.BigDecimal;

/**
 * 통계 합계(매퍼 결과). TRANSFER 제외.
 * {@code ownSpending}/{@code spentByOthers}는 basis 가 없으면(레거시) 매퍼가 계산해도 서비스가 버린다 —
 * 항상 subjectId 기준으로 계산되므로, basis 없을 때는 응답에 그대로 노출하지 않는다(architecture/27 §3.2).
 */
public record StatTotals(
        BigDecimal totalIncome,
        BigDecimal totalExpense,
        BigDecimal ownSpending,
        BigDecimal spentByOthers
) {
}
