package com.familyos.comment.repository;

import com.familyos.comment.dto.CommentCountRow;
import com.familyos.comment.entity.Comment;
import com.familyos.comment.entity.CommentTargetType;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    Optional<Comment> findByIdAndFamilyId(Long id, Long familyId);

    /** 오래된 순, cursor(마지막 id) 초과(K8). {@code @SoftDelete}가 삭제 행을 자동으로 뺀다. */
    @Query("SELECT c FROM Comment c WHERE c.familyId = :familyId AND c.targetType = :targetType "
            + "AND c.targetId = :targetId AND (:cursor IS NULL OR c.id > :cursor) ORDER BY c.id ASC")
    List<Comment> findPage(@Param("familyId") Long familyId, @Param("targetType") CommentTargetType targetType,
                           @Param("targetId") Long targetId, @Param("cursor") @Nullable Long cursor,
                           Pageable pageable);

    /** 레이트 리밋(K6) — 같은 작성자가 같은 대상에 쓴, 창 안의 코멘트 수를 DB 카운트로 판정. */
    long countByFamilyIdAndTargetTypeAndTargetIdAndCreatedByAndCreatedAtAfter(
            Long familyId, CommentTargetType targetType, Long targetId, Long createdBy, Instant after);

    /** 대상 id 묶음에 대한 단일 GROUP BY(K13, N+1 금지). */
    @Query("SELECT new com.familyos.comment.dto.CommentCountRow(c.targetId, COUNT(c)) FROM Comment c "
            + "WHERE c.familyId = :familyId AND c.targetType = :targetType AND c.targetId IN :targetIds "
            + "GROUP BY c.targetId")
    List<CommentCountRow> countByTargets(@Param("familyId") Long familyId,
                                          @Param("targetType") CommentTargetType targetType,
                                          @Param("targetIds") Collection<Long> targetIds);

    /** 그 대상에 코멘트한 적 있는 사람(대화 참여자, K9 COMMENT_ADDED 수신자 후보). */
    @Query("SELECT DISTINCT c.createdBy FROM Comment c WHERE c.familyId = :familyId "
            + "AND c.targetType = :targetType AND c.targetId = :targetId AND c.createdBy IS NOT NULL")
    List<Long> findDistinctAuthorsByTarget(@Param("familyId") Long familyId,
                                           @Param("targetType") CommentTargetType targetType,
                                           @Param("targetId") Long targetId);
}
