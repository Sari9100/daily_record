package com.familyos.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 앱 내 알림(S5, architecture/35). <b>BaseEntity 미상속</b>(CLAUDE.md 1-1 예외, {@code refresh_token}과
 * 같은 축) — {@code created_at}은 여기서 {@link Instant#now()}로 채우고, soft-delete는 {@code @SoftDelete}
 * 대신 {@link SQLRestriction}(조회 시 자동 WHERE)과 {@link #cancel(Instant)}(쓰기 시 직접 set)로 관리한다.
 *
 * <p>{@code dedupeKey}가 있으면 {@code (recipient_person_id, dedupe_key)} 유니크(N7) — 같은 달 같은
 * 경고를 중복 생성하지 않는다. {@link #cancel}은 N8(보이기 전 삭제) 전용 — soft-delete와 동시에
 * dedupeKey를 비워 같은 키로 다시 알림이 생길 수 있게 한다.
 */
@Entity
@Table(name = "notification")
@SQLRestriction("deleted_at IS NULL")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "family_id", nullable = false, updatable = false)
    private Long familyId;

    @Column(name = "recipient_person_id", nullable = false, updatable = false)
    private Long recipientPersonId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private NotificationType type;

    @Column(name = "transaction_id", updatable = false)
    private @Nullable Long transactionId;

    @Column(name = "account_id", updatable = false)
    private @Nullable Long accountId;

    @Column(name = "payload_json", columnDefinition = "json", updatable = false)
    private @Nullable String payloadJson;

    @Column(name = "dedupe_key")
    private @Nullable String dedupeKey;

    @Column(name = "visible_after", nullable = false, updatable = false)
    private Instant visibleAfter;

    @Column(name = "read_at")
    private @Nullable Instant readAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** [N-4a P2·P6] 발송기가 보낸 시각(최대 1회) — null이면 아직 안 보냄. V15 배포 시 기존 행은 전부 채워진다. */
    @Column(name = "pushed_at")
    private @Nullable Instant pushedAt;

    @Column(name = "deleted_at")
    private @Nullable Instant deletedAt;

    protected Notification() {
    }

    public Notification(Long familyId, Long recipientPersonId, NotificationType type,
                        @Nullable Long transactionId, @Nullable Long accountId,
                        @Nullable String payloadJson, @Nullable String dedupeKey, Instant visibleAfter) {
        this.familyId = familyId;
        this.recipientPersonId = recipientPersonId;
        this.type = type;
        this.transactionId = transactionId;
        this.accountId = accountId;
        this.payloadJson = payloadJson;
        this.dedupeKey = dedupeKey;
        this.visibleAfter = visibleAfter;
        this.createdAt = Instant.now();
    }

    public @Nullable Long getId() {
        return id;
    }

    public Long getFamilyId() {
        return familyId;
    }

    public Long getRecipientPersonId() {
        return recipientPersonId;
    }

    public NotificationType getType() {
        return type;
    }

    public @Nullable Long getTransactionId() {
        return transactionId;
    }

    public @Nullable Long getAccountId() {
        return accountId;
    }

    public @Nullable String getPayloadJson() {
        return payloadJson;
    }

    public @Nullable String getDedupeKey() {
        return dedupeKey;
    }

    public Instant getVisibleAfter() {
        return visibleAfter;
    }

    public @Nullable Instant getReadAt() {
        return readAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public @Nullable Instant getPushedAt() {
        return pushedAt;
    }

    /** [N-4a P6] 디스패처가 보내기 전에 먼저 호출 — 전송 성패와 무관하게 최대 1회만 전달. */
    public void markPushed(Instant when) {
        this.pushedAt = when;
    }

    public boolean isRead() {
        return readAt != null;
    }

    public void markRead(Instant when) {
        this.readAt = when;
    }

    /** [N8] 보이기 전(visible_after > now) 거래 삭제 → soft-delete + dedupe 키 해제. */
    public void cancel(Instant when) {
        this.deletedAt = when;
        this.dedupeKey = null;
    }
}
