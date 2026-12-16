package com.familyos.comment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 코멘트의 @멘션(architecture/39, K7). <b>BaseEntity 미상속</b>(V12 {@code notification}과 같은 축) —
 * {@code created_at}은 여기서 직접 채우고, soft-delete는 {@link SQLRestriction}(조회 시 자동 WHERE)과
 * {@link #softDelete(Instant)}(쓰기 시 직접 set)로 관리한다. 수정으로 멘션이 빠지면 물리 삭제하지 않고
 * soft-delete하고, 다시 넣으면 새 행을 만든다(DDL {@code alive_uk} 유니크).
 */
@Entity
@Table(name = "comment_mention")
@SQLRestriction("deleted_at IS NULL")
public class CommentMention {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "comment_id", nullable = false, updatable = false)
    private Long commentId;

    @Column(name = "person_id", nullable = false, updatable = false)
    private Long personId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "deleted_at")
    private @Nullable Instant deletedAt;

    protected CommentMention() {
    }

    public CommentMention(Long commentId, Long personId) {
        this.commentId = commentId;
        this.personId = personId;
        this.createdAt = Instant.now();
    }

    public @Nullable Long getId() {
        return id;
    }

    public Long getCommentId() {
        return commentId;
    }

    public Long getPersonId() {
        return personId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void softDelete(Instant when) {
        this.deletedAt = when;
    }
}
