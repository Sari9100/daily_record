package com.familyos.comment.dto;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** PATCH /api/v1/comments/{id}. 작성자만(K4). mentionPersonIds 는 전체 교체(없으면 빈 목록과 동일). */
public record CommentUpdateRequest(
        String body,
        @Nullable List<Long> mentionPersonIds
) {
}
