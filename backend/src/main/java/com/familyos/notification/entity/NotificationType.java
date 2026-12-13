package com.familyos.notification.entity;

/** S5(architecture/35 N2) — 이번 단계의 알림 4종. TX_EDITED/DELETED_BY_OWNER는 S6, 코멘트는 S8. */
public enum NotificationType {
    SHARED_ACCOUNT_SPEND,
    LIMIT_NEAR,
    LIMIT_EXCEEDED,
    GRANT_CHANGED
}
