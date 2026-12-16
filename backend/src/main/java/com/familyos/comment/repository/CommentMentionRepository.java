package com.familyos.comment.repository;

import com.familyos.comment.entity.CommentMention;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/** {@code @SQLRestriction("deleted_at IS NULL")}이 soft-delete된 멘션을 자동으로 뺀다. */
public interface CommentMentionRepository extends JpaRepository<CommentMention, Long> {

    List<CommentMention> findByCommentId(Long commentId);

    List<CommentMention> findByCommentIdIn(Collection<Long> commentIds);
}
