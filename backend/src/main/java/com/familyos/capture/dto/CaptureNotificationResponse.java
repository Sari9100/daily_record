package com.familyos.capture.dto;

import com.familyos.capture.entity.CaptureAppCode;
import com.familyos.capture.entity.CaptureStatus;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/** 받은 알림 목록 화면 응답(architecture/53 §2). 1단계는 status가 거의 전부 RECEIVED/DUPLICATE다. */
public record CaptureNotificationResponse(
        Long id,
        CaptureAppCode appCode,
        @Nullable String title,
        @Nullable String subtitle,
        @Nullable String body,
        Instant receivedAt,
        CaptureStatus status
) {
}
