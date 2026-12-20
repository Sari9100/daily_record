package com.familyos.push;

import com.familyos.notification.entity.NotificationType;
import org.jspecify.annotations.Nullable;

/**
 * [P7] 알림→이동 URL 규칙 — 프론트 {@code NotificationList.go()}(UX-7·UX-9)와 같은 규칙을 서버에도 둔다
 * (푸시 알림을 누르면 앱 안의 같은 화면으로 가게 하기 위해).
 *
 * <p>프론트 실제 코드의 마지막 폴백은 스펙 문서가 적은 {@code "/notifications"}가 아니라
 * {@code "/ledger?seg=accounts"}다(UX-9 구현 당시 확인) — 이 클래스는 "같은 규칙"이라는 원 의도를 따라
 * 실제 프론트 코드를 그대로 옮겼다(§32-2 임의 결정). 다만 오늘 있는 8종 알림은 전부 그 앞의 분기에서
 * 걸리거나 transactionId가 있어 이 마지막 폴백 자체가 실제로는 쓰이지 않는다(TX_EDITED/DELETED_BY_OWNER·
 * LIMIT_NEAR/EXCEEDED·GRANT_CHANGED·COMMENT_*는 각자 분기, SHARED_ACCOUNT_SPEND는 항상 transactionId 보유).
 */
public final class PushLinks {

    private PushLinks() {
    }

    public static String urlFor(NotificationType type, @Nullable Long transactionId,
                                @Nullable String targetType, @Nullable Long targetId) {
        if (type == NotificationType.COMMENT_ADDED || type == NotificationType.COMMENT_MENTION) {
            if (targetType == null || targetId == null) {
                return "/notifications";
            }
            return switch (targetType) {
                case "TRANSACTION" -> "/transaction/" + targetId + "?tab=comments";
                case "SCHEDULE" -> "/schedule/" + targetId + "?tab=comments";
                case "DIARY" -> "/diary/" + targetId + "?tab=comments";
                case "EVENT" -> "/collection/" + targetId + "?tab=comments";
                default -> "/notifications";
            };
        }
        if (type == NotificationType.TX_EDITED_BY_OWNER || type == NotificationType.TX_DELETED_BY_OWNER) {
            return "/ledger-history";
        }
        if (type == NotificationType.LIMIT_NEAR || type == NotificationType.LIMIT_EXCEEDED
                || type == NotificationType.GRANT_CHANGED) {
            return "/ledger?seg=accounts";
        }
        if (transactionId != null) {
            return "/transaction/" + transactionId;
        }
        return "/ledger?seg=accounts";
    }
}
