package com.familyos.collection.dto;

import com.familyos.collection.entity.Collection;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CollectionResponse(
        Long id,
        String name,
        @Nullable String description,
        @Nullable Long coverPhotoId,
        @Nullable Instant startedAt,
        @Nullable Instant endedAt,
        List<String> tags,
        CollectionStatus status,
        List<Long> memberIds,
        List<String> guestNames,
        BigDecimal visibleExpense,
        int photoCount,
        /** [S8, architecture/39 K13] 이벤트(EVENT) 자체의 코멘트 수. */
        int commentCount
) {
    /** 목록·단건 — 집계(V5)가 정확한 값으로 채워진다. */
    public static CollectionResponse from(Collection c, List<String> tags, CollectionStatus status,
                                          List<Long> memberIds, List<String> guestNames,
                                          BigDecimal visibleExpense, int photoCount, int commentCount) {
        return new CollectionResponse(
                c.getId(), c.getName(), c.getDescription(), c.getCoverPhotoId(),
                c.getStartedAt(), c.getEndedAt(), tags, status, memberIds, guestNames,
                visibleExpense, photoCount, commentCount);
    }

    /** 생성·수정 응답 — 집계값은 0으로 둔다(§2.1, 바로 그 자리에서는 연결된 거래·사진·코멘트가 없거나 재계산이 불필요). */
    public static CollectionResponse from(Collection c, List<String> tags, CollectionStatus status,
                                          List<Long> memberIds, List<String> guestNames) {
        return from(c, tags, status, memberIds, guestNames, BigDecimal.ZERO, 0, 0);
    }
}
