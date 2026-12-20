package com.familyos.person.dto;

import org.jspecify.annotations.Nullable;

/**
 * [S5 N13 + S8 K15 + N-4a P17] PUT /api/v1/me/settings/notifications — 전체 교체. notifyMinAmount=null은
 * 하한 없음. notifyComments·notifyDailyBrief 는 nullable — null 이면 기존 값 유지(옛 프론트가 이 필드를
 * 안 보내도 호환, K-F6와 같은 방식).
 */
public record UpdateNotificationSettingRequest(
        boolean notifySharedSpend,
        @Nullable Long notifyMinAmount,
        @Nullable Boolean notifyComments,
        @Nullable Boolean notifyDailyBrief) {
}
