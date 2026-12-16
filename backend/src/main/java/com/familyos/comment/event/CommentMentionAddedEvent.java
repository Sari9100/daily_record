package com.familyos.comment.event;

import com.familyos.comment.entity.CommentTargetType;

import java.util.List;

/**
 * [architecture/39 K9] 코멘트 수정으로 새로 추가된 멘션. {@code COMMENT_MENTION}만 보낸다 — 수정만으로는
 * {@code COMMENT_ADDED}를 다시 보내지 않는다.
 */
public record CommentMentionAddedEvent(
        Long familyId,
        Long commentId,
        CommentTargetType targetType,
        Long targetId,
        Long actorPersonId,
        List<Long> newMentionPersonIds
) {
}
