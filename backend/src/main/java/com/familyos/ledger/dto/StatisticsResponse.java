package com.familyos.ledger.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.List;

/**
 * GET /api/v1/transactions/statistics 응답. TRANSFER 는 모든 집계에서 제외.
 *
 * <p>S4(architecture/27): {@code basis} 없이 부르면(레거시, Y1) {@code totalIncome}·{@code totalExpense}·
 * {@code byCategory}·{@code byMonth}는 지금과 같고, {@code basis}·{@code ownSpending}·{@code spentByOthers}는
 * null, {@code byActor}는 빈 리스트다. {@code familyAccountSpending}은 basis 유무와 무관하게 항상 같은 방식으로
 * 계산된다(Y4).
 */
public record StatisticsResponse(
        BigDecimal totalIncome,
        BigDecimal totalExpense,
        List<CategoryStat> byCategory,
        List<MonthStat> byMonth,
        @Nullable String basis,
        @Nullable BigDecimal ownSpending,
        @Nullable BigDecimal spentByOthers,
        BigDecimal familyAccountSpending,
        List<ActorStat> byActor
) {
}
