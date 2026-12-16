package com.familyos.comment.dto;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/** GET/POST/PATCH /api/v1/comments 응답(architecture/39 K8). */
public record CommentResponse(
        Long id,
        Author author,
        String body,
        List<MentionRef> mentions,
        Instant createdAt,
        @Nullable Instant editedAt,
        boolean canEdit,
        boolean canDelete
) {
    public record Author(Long personId, String name) {
    }

    public record MentionRef(Long personId, String name) {
    }
}
