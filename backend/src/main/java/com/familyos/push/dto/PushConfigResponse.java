package com.familyos.push.dto;

import org.jspecify.annotations.Nullable;

/** [P13] GET /api/v1/push/config. enabled=false면 vapidPublicKey도 null(화면이 전체 기능을 숨긴다). */
public record PushConfigResponse(boolean enabled, @Nullable String vapidPublicKey) {
}
