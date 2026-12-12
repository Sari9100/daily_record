package com.familyos.collection.dto;

/** [R-b §2.5] 일괄 연결 응답 — 실제로 연결된 개수. */
public record CollectionItemsResponse(
        int transactions,
        int diaries,
        int photos
) {
}
