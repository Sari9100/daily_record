package com.familyos.collection.dto;

import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * 묶음(이벤트) 생성/수정. coverPhotoId 는 photo 도메인 구현 시 별도 설정.
 *
 * <p>[R-b V2·V3, D3] {@code memberIds}/{@code guestNames} 는 null 이면 기존 값을 유지하고(기존 화면이
 * 필드 없이 PUT해도 지워지지 않는다), {@code []}이면 비운다. 서비스 계층에서 null/empty 를 구분한다.
 */
public record CollectionRequest(
        @NotBlank String name,
        @Nullable String description,
        @Nullable Instant startedAt,
        @Nullable Instant endedAt,
        @Nullable List<Long> tagIds,
        @Nullable List<Long> memberIds,
        @Nullable List<String> guestNames
) {
    public List<Long> tagIdsOrEmpty() {
        return tagIds == null ? List.of() : tagIds;
    }
}
