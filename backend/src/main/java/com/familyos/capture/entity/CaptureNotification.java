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
 * 폰에서 캡처해 보낸 알림 원문 저장(architecture/53 §1.1, D5). <b>BaseEntity 미상속</b> — 원문
 * 스냅샷이라 수정이력·소프트삭제의 의미가 없다(수정 자체를 하지 않는다 — 2단계의 파싱 결과 필드
 * {@code status}/{@code transactionId}/{@code processedAt}만 나중에 채워진다). 알림 보관기간 만료
 * (원안 §7, 2단계 이후)는 행을 지우지 않고 본문만 비우는 별도 컬럼으로 표현할 예정이다.
 *
 * <p>1단계는 {@link CaptureStatus#RECEIVED}/{@link CaptureStatus#DUPLICATE}만 실제로 쓴다(§1.6 재수신
 * 판별). {@code parser_version}/{@code attempt_count}/{@code transaction_id}/{@code processed_at}은
 * 2단계 이후 몫이라 1단계에서는 항상 비워 둔다. {@code created_at}은 {@link Instant#now()}로 직접 채운다.
 */
@Entity
@Table(name = "capture_notification")
public class CaptureNotification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "family_id", nullable = false, updatable = false)
    private Long familyId;

    @Column(name = "device_id", nullable = false, updatable = false)
    private Long deviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "app_code", nullable = false, updatable = false, length = 30)
    private CaptureAppCode appCode;

    @Column(name = "app_code_raw", updatable = false, length = 50)
    private @Nullable String appCodeRaw;

    @Column(name = "title", updatable = false, length = 500)
    private @Nullable String title;

    @Column(name = "subtitle", updatable = false, length = 500)
    private @Nullable String subtitle;

    @Column(name = "body", updatable = false)
    private @Nullable String body;

    @Column(name = "content_hash", nullable = false, updatable = false, length = 64)
    private String contentHash;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CaptureStatus status;

    @Column(name = "status_reason", length = 200)
    private @Nullable String statusReason;

    @Column(name = "parser_version", length = 30)
    private @Nullable String parserVersion;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "transaction_id")
    private @Nullable Long transactionId;

    @Column(name = "processed_at")
    private @Nullable Instant processedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CaptureNotification() {
    }

    public CaptureNotification(Long familyId, Long deviceId, CaptureAppCode appCode, @Nullable String appCodeRaw,
                               @Nullable String title, @Nullable String subtitle, @Nullable String body,
                               String contentHash, Instant receivedAt, CaptureStatus status,
                               @Nullable String statusReason) {
        this.familyId = familyId;
        this.deviceId = deviceId;
        this.appCode = appCode;
        this.appCodeRaw = appCodeRaw;
        this.title = title;
        this.subtitle = subtitle;
        this.body = body;
        this.contentHash = contentHash;
        this.receivedAt = receivedAt;
        this.status = status;
        this.statusReason = statusReason;
        this.attemptCount = 0;
        this.createdAt = Instant.now();
    }

    public @Nullable Long getId() {
        return id;
    }

    public Long getFamilyId() {
        return familyId;
    }

    public Long getDeviceId() {
        return deviceId;
    }

    public CaptureAppCode getAppCode() {
        return appCode;
    }

    public @Nullable String getAppCodeRaw() {
        return appCodeRaw;
    }

    public @Nullable String getTitle() {
        return title;
    }

    public @Nullable String getSubtitle() {
        return subtitle;
    }

    public @Nullable String getBody() {
        return body;
    }

    public String getContentHash() {
        return contentHash;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public CaptureStatus getStatus() {
        return status;
    }

    public @Nullable String getStatusReason() {
        return statusReason;
    }

    public @Nullable String getParserVersion() {
        return parserVersion;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public @Nullable Long getTransactionId() {
        return transactionId;
    }

    public @Nullable Instant getProcessedAt() {
        return processedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
