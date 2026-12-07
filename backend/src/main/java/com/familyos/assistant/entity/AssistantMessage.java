package com.familyos.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

/** 대화 메시지 1건(architecture/23 §4.1). 본인만 조회 — person_id 조건은 서비스/Repository 쿼리가 강제한다. */
@Entity
@Table(name = "assistant_message")
public class AssistantMessage extends AssistantEntity {

    @Column(name = "family_id", nullable = false, updatable = false)
    private @Nullable Long familyId;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private @Nullable Long conversationId;

    @Column(name = "person_id", nullable = false, updatable = false)
    private @Nullable Long personId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16, updatable = false)
    private @Nullable MessageRole role;

    @Column(name = "content", nullable = false, columnDefinition = "MEDIUMTEXT")
    private @Nullable String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private @Nullable MessageStatus status;

    protected AssistantMessage() {
    }

    public AssistantMessage(Long familyId, Long conversationId, Long personId, MessageRole role,
                            String content, MessageStatus status) {
        this.familyId = familyId;
        this.conversationId = conversationId;
        this.personId = personId;
        this.role = role;
        this.content = content;
        this.status = status;
    }

    public @Nullable Long getFamilyId() {
        return familyId;
    }

    public @Nullable Long getConversationId() {
        return conversationId;
    }

    public @Nullable Long getPersonId() {
        return personId;
    }

    public @Nullable MessageRole getRole() {
        return role;
    }

    public @Nullable String getContent() {
        return content;
    }

    public @Nullable MessageStatus getStatus() {
        return status;
    }
}
