package com.familyos.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 사람별 Hermes 대화방(architecture/23 §4.1). {@code closed_at} 이 null 인 것이 "현재" 대화 —
 * {@code /conversations/new} 로 닫으면 다음 {@code /chat} 이 새 Hermes 세션으로 시작한다.
 */
@Entity
@Table(name = "assistant_conversation")
public class AssistantConversation extends AssistantEntity {

    @Column(name = "family_id", nullable = false, updatable = false)
    private @Nullable Long familyId;

    @Column(name = "person_id", nullable = false, updatable = false)
    private @Nullable Long personId;

    @Column(name = "hermes_session_id", length = 128)
    private @Nullable String hermesSessionId;

    @Column(name = "closed_at")
    private @Nullable Instant closedAt;

    protected AssistantConversation() {
    }

    public AssistantConversation(Long familyId, Long personId) {
        this.familyId = familyId;
        this.personId = personId;
    }

    public @Nullable Long getFamilyId() {
        return familyId;
    }

    public @Nullable Long getPersonId() {
        return personId;
    }

    public @Nullable String getHermesSessionId() {
        return hermesSessionId;
    }

    public void setHermesSessionId(@Nullable String hermesSessionId) {
        this.hermesSessionId = hermesSessionId;
    }

    public @Nullable Instant getClosedAt() {
        return closedAt;
    }

    public void close(Instant now) {
        this.closedAt = now;
    }
}
