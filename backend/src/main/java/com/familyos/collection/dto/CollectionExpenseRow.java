package com.familyos.collection.dto;

import java.math.BigDecimal;

/** [R-b V5] 이벤트별 열람 가능 지출 합계(매퍼 GROUP BY 결과). */
public record CollectionExpenseRow(
        Long collectionId,
        BigDecimal expense
) {
}
