package com.familyos.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

/**
 * assistant 도메인 전용 상위 클래스(architecture/23 §4.1).
 *
 * <p>{@link com.familyos.common.entity.BaseEntity} 와 달리 <b>soft delete 를 쓰지 않는다</b> —
 * 이 도메인(채팅 기록)에는 삭제 API 자체가 없다(물리 보존만). 그래서 {@code deleted_at}/{@code
 * deleted_by}/{@code created_by}/{@code updated_by} 컬럼이 없다(V6 DDL 과 1:1). created_at/updated_at
 * 은 기존 {@code AuditingEntityListener} 를 그대로 재사용(앱 전역 {@code @EnableJpaAuditing} 적용 중).
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class AssistantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private @Nullable Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private @Nullable Instant updatedAt;

    public @Nullable Long getId() {
        return id;
    }

    public @Nullable Instant getCreatedAt() {
        return createdAt;
    }

    public @Nullable Instant getUpdatedAt() {
        return updatedAt;
    }
}
