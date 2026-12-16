package com.familyos.notification.entity;

/** S5(architecture/35 N2) 4종 + S6(architecture/36 H16) 2종 + S8(architecture/39 K9) 2종. */
public enum NotificationType {
    SHARED_ACCOUNT_SPEND,
    LIMIT_NEAR,
    LIMIT_EXCEEDED,
    GRANT_CHANGED,
    TX_EDITED_BY_OWNER,
    TX_DELETED_BY_OWNER,
    COMMENT_ADDED,
    COMMENT_MENTION
}
