package com.familyos.collection.dto;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** [R-b §2.5] 일괄 연결 요청. 각각 선택 — 없으면 그 종류는 건드리지 않는다. */
public record CollectionItemsRequest(
        @Nullable List<Long> transactionIds,
        @Nullable List<Long> diaryIds,
        @Nullable List<Long> photoIds
) {
    public List<Long> transactionIdsOrEmpty() {
        return transactionIds == null ? List.of() : transactionIds;
    }

    public List<Long> diaryIdsOrEmpty() {
        return diaryIds == null ? List.of() : diaryIds;
    }

    public List<Long> photoIdsOrEmpty() {
        return photoIds == null ? List.of() : photoIds;
    }
}
