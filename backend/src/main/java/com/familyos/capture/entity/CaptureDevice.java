package com.familyos.capture.entity;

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
 * 알림을 캡처해 보내는 기기(폰) 등록(architecture/53 §1.1, D5). <b>BaseEntity 미상속</b> —
 * {@code notification}/{@code push_subscription}과 같은 축: 이 행 자체가 원문·스냅샷성 데이터라
 * 수정이력이나 소프트삭제의 의미가 없다. 토큰 폐기는 물리 삭제가 아니라 {@link #revoke}가 채우는
 * {@code revoked_at}으로 표현한다(폐기 후에도 과거 수신 기록의 device FK가 끊기지 않게).
 *
 * <p>{@code created_at}은 {@link Instant#now()}로 직접 채운다(DB 디폴트 없음, CLAUDE.md 1-1 예외 그룹과 동일).
 */
@Entity
@Table(name = "capture_device")
public class CaptureDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "family_id", nullable = false, updatable = false)
    private Long familyId;

    @Column(name = "person_id", nullable = false, updatable = false)
    private Long personId;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false, updatable = false, length = 10)
    private CapturePlatform platform;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Column(name = "last_seen_at")
    private @Nullable Instant lastSeenAt;

    @Column(name = "revoked_at")
    private @Nullable Instant revokedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CaptureDevice() {
    }

    public CaptureDevice(Long familyId, Long personId, String name, CapturePlatform platform, String tokenHash) {
        this.familyId = familyId;
        this.personId = personId;
        this.name = name;
        this.platform = platform;
        this.tokenHash = tokenHash;
        this.createdAt = Instant.now();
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

    public String getName() {
        return name;
    }

    public CapturePlatform getPlatform() {
        return platform;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public @Nullable Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public @Nullable Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    /** §1.4 — 토큰 검증에 성공할 때마다 갱신("마지막 수신 시각"으로 화면에 노출). */
    public void markSeen(Instant when) {
        this.lastSeenAt = when;
    }

    /** 물리 삭제 대신 폐기 시각만 채운다 — 과거 capture_notification.device_id FK는 그대로 유지. */
    public void revoke(Instant when) {
        this.revokedAt = when;
    }
}
