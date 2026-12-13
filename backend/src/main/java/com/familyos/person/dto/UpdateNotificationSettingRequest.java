package com.familyos.person.dto;

import org.jspecify.annotations.Nullable;

/** [S5 N13] PUT /api/v1/me/settings/notifications — 전체 교체. notifyMinAmount=null은 하한 없음. */
public record UpdateNotificationSettingRequest(boolean notifySharedSpend, @Nullable Long notifyMinAmount) {
}
