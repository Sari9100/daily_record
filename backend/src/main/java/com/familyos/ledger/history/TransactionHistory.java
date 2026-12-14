package com.familyos.ledger.history;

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
 * 거래 변경 이력(S6, architecture/36 H1). <b>BaseEntity 미상속</b>(CLAUDE.md 1-1 예외,
 * {@code notification}·{@code refresh_token}과 같은 축) — 추가 전용이고 영구 보관이라 soft-delete
 * 자체가 없다(삭제·정리 작업 없음). {@code changedAt}은 여기서 {@link Instant#now()}로 채운다.
 *
 * <p>금액·메모가 {@code beforeJson}/{@code afterJson}에 들어간다 — <b>로그에 출력하지 않는다</b>(H10).
 */
@Entity
@Table(name = "transaction_history")
public class TransactionHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "family_id", nullable = false, updatable = false)
    private Long familyId;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private Long transactionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, updatable = false)
    private HistoryAction action;

    @Column(name = "changed_by_person_id", updatable = false)
    private @Nullable Long changedByPersonId;

    @Enumerated(EnumType.STRING)
    @Column(name = "changed_via", nullable = false, updatable = false)
    private ChangedVia changedVia;

    /** 바뀐 필드의 쉼표 목록(이름 스냅샷 키는 제외, H8). */
    @Column(name = "changed_fields", updatable = false)
    private @Nullable String changedFields;

    @Column(name = "before_json", columnDefinition = "json", updatable = false)
    private @Nullable String beforeJson;

    @Column(name = "after_json", columnDefinition = "json", updatable = false)
    private @Nullable String afterJson;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected TransactionHistory() {
    }

    public TransactionHistory(Long familyId, Long transactionId, HistoryAction action,
                              @Nullable Long changedByPersonId, ChangedVia changedVia,
                              @Nullable String changedFields, @Nullable String beforeJson, @Nullable String afterJson) {
        this.familyId = familyId;
        this.transactionId = transactionId;
        this.action = action;
        this.changedByPersonId = changedByPersonId;
        this.changedVia = changedVia;
        this.changedFields = changedFields;
        this.beforeJson = beforeJson;
        this.afterJson = afterJson;
        this.changedAt = Instant.now();
    }

    public @Nullable Long getId() {
        return id;
    }

    public Long getFamilyId() {
        return familyId;
    }

    public Long getTransactionId() {
        return transactionId;
    }

    public HistoryAction getAction() {
        return action;
    }

    public @Nullable Long getChangedByPersonId() {
        return changedByPersonId;
    }

    public ChangedVia getChangedVia() {
        return changedVia;
    }

    public @Nullable String getChangedFields() {
        return changedFields;
    }

    public @Nullable String getBeforeJson() {
        return beforeJson;
    }

    public @Nullable String getAfterJson() {
        return afterJson;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
