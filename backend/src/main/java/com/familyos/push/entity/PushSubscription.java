package com.familyos.push.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 푸시 구독(architecture/45 P1) — 기술 테이블이라 <b>soft-delete를 쓰지 않는다</b>(의도된 차이,
 * CLAUDE.md 1-1의 예외 목록과 같은 축: {@code refresh_token}처럼 BaseEntity를 상속하지 않고 물리
 * 관리한다). 만료(404/410)되거나 구독을 해제하면 행을 그냥 지운다.
 *
 * <p>같은 endpoint가 다시 등록되면({@code endpoint_hash} UNIQUE) 같은 기기에서 다른 사람이 로그인한
 * 것으로 보고 {@link #reassign}으로 소유자(family/person)를 덮어쓴다(upsert, P1).
 */
@Entity
@Table(name = "push_subscription")
public class PushSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "family_id", nullable = false)
    private Long familyId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false)
    private PushKind kind;

    @Column(name = "endpoint", nullable = false, length = 1024)
    private String endpoint;

    @Column(name = "endpoint_hash", nullable = false, updatable = false, length = 64)
    private String endpointHash;

    @Column(name = "p256dh")
    private @Nullable String p256dh;

    @Column(name = "auth")
    private @Nullable String auth;

    @Column(name = "user_agent")
    private @Nullable String userAgent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "last_success_at")
    private @Nullable Instant lastSuccessAt;

    @Column(name = "failure_count", nullable = false)
    private int failureCount;

    protected PushSubscription() {
    }

    public PushSubscription(Long familyId, Long personId, PushKind kind, String endpoint, String endpointHash,
                            @Nullable String p256dh, @Nullable String auth, @Nullable String userAgent) {
        this.familyId = familyId;
        this.personId = personId;
        this.kind = kind;
        this.endpoint = endpoint;
        this.endpointHash = endpointHash;
        this.p256dh = p256dh;
        this.auth = auth;
        this.userAgent = userAgent;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        this.failureCount = 0;
    }

    public @Nullable Long getId() {
        return id;
    }

    public Long getFamilyId() {
        return familyId;
    }

    public Long getPersonId() {
        return personId;
    }

    public PushKind getKind() {
        return kind;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getEndpointHash() {
        return endpointHash;
    }

    public @Nullable String getP256dh() {
        return p256dh;
    }

    public @Nullable String getAuth() {
        return auth;
    }

    public int getFailureCount() {
        return failureCount;
    }

    public @Nullable Instant getLastSuccessAt() {
        return lastSuccessAt;
    }

    /** [P1] 같은 endpoint가 다시 등록됨 — 같은 기기에서 다른 사람이 로그인한 경우를 포함해 소유자를 덮어쓴다. */
    public void reassign(Long familyId, Long personId, @Nullable String p256dh, @Nullable String auth,
                         @Nullable String userAgent) {
        this.familyId = familyId;
        this.personId = personId;
        this.p256dh = p256dh;
        this.auth = auth;
        this.userAgent = userAgent;
        this.updatedAt = Instant.now();
    }

    /** [P8] 전송 성공 — 실패 카운트 리셋. */
    public void recordSuccess(Instant when) {
        this.failureCount = 0;
        this.lastSuccessAt = when;
        this.updatedAt = when;
    }

    /** [P8] 전송 실패(404/410 제외, 그 쪽은 호출부가 바로 삭제) — 카운트만 증가. */
    public void recordFailure() {
        this.failureCount++;
        this.updatedAt = Instant.now();
    }

    /** [P8] 실패가 20회 넘게 쌓이면 삭제 대상. */
    public boolean shouldBeRemoved() {
        return failureCount >= 20;
    }
}
