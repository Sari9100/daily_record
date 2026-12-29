package com.familyos.capture.dto;

import com.familyos.capture.entity.CapturePlatform;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 기기 등록 요청(JWT, architecture/53 §1.2). family_id/person_id는 FamilyContext에서만 받는다. */
public record CaptureDeviceCreateRequest(
        @NotBlank @Size(max = 50) String name,
        @NotNull CapturePlatform platform
) {
}
