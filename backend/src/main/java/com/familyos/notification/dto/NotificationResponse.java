package com.familyos.notification.dto;

import com.familyos.notification.entity.Notification;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * [N12] 알림 응답. {@code createdAt}은 {@code visible_after}(실제 생성시각이 아니라 "보인 시각").
 *
 * <p>[UX-7 U3] {@code actorPersonId}·{@code actorName}·{@code detail}은 payload JSON의
 * {@code actorPersonId}·{@code personName}·{@code detail} 키를 꺼낸 값 — 이 세 키를 추가하기 전에 만들어진
 * 기존 알림 행은 payload에 키가 없어 전부 {@code null}이다(화면은 아바타 없이 문장만 그린다, U6).
 */
public record NotificationResponse(
        Long id,
        String type,
        String message,
        @Nullable Long transactionId,
        @Nullable Long accountId,
        Instant createdAt,
        boolean read,
        @Nullable Long actorPersonId,
        @Nullable String actorName,
        @Nullable String detail
) {
    public static NotificationResponse of(Notification n, String message,
                                          @Nullable Long actorPersonId, @Nullable String actorName, @Nullable String detail) {
        return new NotificationResponse(n.getId(), n.getType().name(), message,
                n.getTransactionId(), n.getAccountId(), n.getVisibleAfter(), n.isRead(),
                actorPersonId, actorName, detail);
    }
}
