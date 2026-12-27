package com.familyos.capture.dto;

import com.familyos.capture.entity.CapturePlatform;

/**
 * 기기 등록 응답 — {@code token}(평문)은 <b>이 응답에만 1회</b> 노출된다(architecture/53 §1.4).
 * DB에는 해시만 저장되므로 이후에는 다시 조회할 방법이 없다 — 클라이언트가 즉시 기기에 저장해야 한다.
 */
public record CaptureDeviceCreateResponse(
        Long id,
        String name,
        CapturePlatform platform,
        String token
) {
}
