package com.familyos.notification.dto;

import com.familyos.notification.entity.Notification;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/** [N12] 알림 응답. {@code createdAt}은 {@code visible_after}(실제 생성시각이 아니라 "보인 시각"). */
public record NotificationResponse(
        Long id,
        String type,
        String message,
        @Nullable Long transactionId,
        @Nullable Long accountId,
        Instant createdAt,
        boolean read
) {
    public static NotificationResponse of(Notification n, String message) {
        return new NotificationResponse(n.getId(), n.getType().name(), message,
                n.getTransactionId(), n.getAccountId(), n.getVisibleAfter(), n.isRead());
    }
}
