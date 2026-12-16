package com.familyos.comment.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 코멘트(architecture/39, S8). {@code visibility} 컬럼을 두지 않는다 — 권한은 대상(target)에
 * 전적으로 위임한다({@code CommentAccessPolicy}, K1). {@code target_type}+{@code target_id}는
 * 다형 참조라 FK가 없다 — 서비스가 대상의 alive·family 를 검증한다.
 */
@Entity
@Table(name = "comment")
public class Comment extends FamilyScopedEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, updatable = false)
    private CommentTargetType targetType;

    @Column(name = "target_id", nullable = false, updatable = false)
    private Long targetId;

    @Column(name = "body", nullable = false, length = 1000)
    private String body;

    @Column(name = "edited_at")
    private @Nullable Instant editedAt;

    protected Comment() {
    }

    public Comment(Long familyId, CommentTargetType targetType, Long targetId, String body) {
        setFamilyId(familyId);
        this.targetType = targetType;
        this.targetId = targetId;
        this.body = body;
    }

    public CommentTargetType getTargetType() {
        return targetType;
    }

    public Long getTargetId() {
        return targetId;
    }

    public String getBody() {
        return body;
    }

    public @Nullable Instant getEditedAt() {
        return editedAt;
    }

    /** 수정(K4) — 본문 교체 + edited_at 기록. */
    public void edit(String body, Instant now) {
        this.body = body;
        this.editedAt = now;
    }
}
