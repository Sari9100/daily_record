package com.familyos.capture.dto;

import com.familyos.capture.entity.CapturePlatform;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/** 기기 목록/관리 화면 응답(JWT, architecture/53 §1.4). 토큰 평문은 담지 않는다. */
public record CaptureDeviceResponse(
        Long id,
        String name,
        CapturePlatform platform,
        @Nullable Instant lastSeenAt,
        boolean isRevoked,
        Instant createdAt
) {
}
