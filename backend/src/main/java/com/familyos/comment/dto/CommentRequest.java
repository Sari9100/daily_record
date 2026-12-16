package com.familyos.comment.dto;

import com.familyos.comment.entity.CommentTargetType;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * POST /api/v1/comments. 본문 검증(공백 제거 후 1~1000자)과 멘션 검증(대상을 볼 수 있는 사람만, 본인
 * 제외)은 서비스 계층에서 한다(K5·K7) — trim 을 먼저 해야 해서 bean validation 으로는 부족하다.
 */
public record CommentRequest(
        @NotNull CommentTargetType targetType,
        @NotNull Long targetId,
        String body,
        @Nullable List<Long> mentionPersonIds
) {
}
