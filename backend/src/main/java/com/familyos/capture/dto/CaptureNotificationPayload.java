package com.familyos.capture.dto;

import org.jspecify.annotations.Nullable;

/**
 * 수신 API({@code POST /api/v1/ingest/notifications}) JSON 본문 형식(architecture/53 §1.3, 원안 §3.1).
 * 일반 텍스트 본문은 이 형식이 아니라 {@code CaptureIngestService}가 직접 "첫 줄=title, 나머지=body"로
 * 나눈다(subtitle 없음).
 */
public record CaptureNotificationPayload(
        @Nullable String title,
        @Nullable String subtitle,
        @Nullable String body
) {
}
