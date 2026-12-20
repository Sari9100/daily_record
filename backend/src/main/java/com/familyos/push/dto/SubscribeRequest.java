package com.familyos.push.dto;

import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

/**
 * [P14] POST /api/v1/me/push-subscriptions. {@code kind="EXPO"}는 N-4b 전까지 400
 * ({@code VALIDATION_ERROR}, "아직 지원하지 않아요" — 서비스 계층에서 검사, kind 값 자체의 형식
 * 검증만 여기서 한다).
 */
public record SubscribeRequest(
        @NotBlank String kind,
        @NotBlank String endpoint,
        @Nullable Keys keys,
        @Nullable String userAgent
) {
    public record Keys(@Nullable String p256dh, @Nullable String auth) {
    }
}
