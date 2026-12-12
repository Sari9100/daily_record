package com.familyos.collection.dto;

import com.familyos.ledger.entity.TransactionType;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * [R-b §2.4] 이벤트 가져오기 후보 — 내가 쓴 것만(V6: TRANSFER 제외, 기록에 속하지 않은 사진, 미연결).
 * 각 목록은 최대 500개(V... 500개 제한). {@code totals} 는 잘리기 전의 개수·합계다.
 */
public record CollectionCandidatesResponse(
        List<CandidateTransaction> transactions,
        List<CandidateDiary> diaries,
        List<CandidatePhoto> photos,
        Totals totals
) {
    public record CandidateTransaction(
            Long id,
            Instant occurredAt,
            TransactionType type,
            BigDecimal amount,
            @Nullable String title
    ) {
    }

    public record CandidateDiary(
            Long id,
            LocalDate recordedOn,
            @Nullable String title
    ) {
    }

    public record CandidatePhoto(
            Long id,
            @Nullable Instant takenAt,
            String thumbnailUrl
    ) {
    }

    public record Totals(
            int transactionCount,
            BigDecimal transactionExpense,
            int diaryCount,
            int photoCount
    ) {
    }
}
