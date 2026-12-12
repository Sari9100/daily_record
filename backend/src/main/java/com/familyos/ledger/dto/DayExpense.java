package com.familyos.ledger.dto;

import java.math.BigDecimal;

/** [R-b V8] 날짜별 지출(매퍼 GROUP BY 결과) — 지출이 있는 날만. {@code date} 는 "yyyy-MM-dd"(뷰어 timezone). */
public record DayExpense(
        String date,
        BigDecimal expense
) {
}
