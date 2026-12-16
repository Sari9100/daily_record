package com.familyos.comment.event;

import com.familyos.comment.entity.CommentTargetType;

import java.util.List;

/**
 * [architecture/39 K9·K12] 코멘트 생성. 리스너가 {@code COMMENT_ADDED}(대상 작성자·거래 PERSON 계좌
 * 소유자·이전 참여자, 작성자 본인·멘션된 사람 제외)와 {@code COMMENT_MENTION}(멘션된 사람, 설정 무관)을
 * 둘 다 처리한다. {@code AFTER_COMMIT}에서 다시 조회하므로 엔티티가 아니라 id만 싣는다(N4 선례와 같음).
 */
public record CommentCreatedEvent(
        Long familyId,
        Long commentId,
        CommentTargetType targetType,
        Long targetId,
        Long actorPersonId,
        List<Long> mentionPersonIds
) {
}
