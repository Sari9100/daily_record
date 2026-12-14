package com.familyos.ledger.history.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.entity.TransactionType;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * [S6 H8] 거래 이력 스냅샷 — {@code before_json}/{@code after_json}의 내용. 이름(계좌·카테고리·태그)은
 * <b>기록 시점 스냅샷</b>이다(참조가 나중에 지워져도 읽힌다). {@code changed_fields}는 이름 키
 * (sourceAccountName 등)는 제외하고 값 키만 비교한다({@code TransactionHistoryService.diff} 참고).
 */
public record TransactionSnapshot(
        TransactionType type,
        BigDecimal amount,
        String currency,
        @Nullable Long sourceAccountId,
        @Nullable String sourceAccountName,
        @Nullable Long targetAccountId,
        @Nullable String targetAccountName,
        @Nullable Long categoryId,
        @Nullable String categoryName,
        @Nullable Long subjectPersonId,
        Visibility visibility,
        Instant occurredAt,
        @Nullable String memo,
        @Nullable Long collectionId,
        List<Long> tagIds,
        List<String> tagNames,
        boolean visibleToGrantees
) {
}
