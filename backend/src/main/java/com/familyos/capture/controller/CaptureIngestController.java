package com.familyos.capture.controller;

import com.familyos.capture.dto.CaptureIngestAckResponse;
import com.familyos.capture.security.CaptureDeviceIdentity;
import com.familyos.capture.security.CaptureDeviceTokenFilter;
import com.familyos.capture.service.CaptureIngestService;
import com.familyos.common.web.ApiResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 알림 원문 수신(architecture/53 §1.3). 인증은 {@link CaptureDeviceTokenFilter}가 끝낸 뒤 신원을
 * 요청 속성에 남겨두므로, 여기서는 그 속성을 {@code @RequestAttribute}로 읽기만 한다 — 요청 바디의
 * family/device 값은 절대 신뢰하지 않는다(원안 §3.3).
 */
@RestController
public class CaptureIngestController {

    private final CaptureIngestService ingestService;

    public CaptureIngestController(CaptureIngestService ingestService) {
        this.ingestService = ingestService;
    }

    @PostMapping(path = "/api/v1/ingest/notifications",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_PLAIN_VALUE})
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<CaptureIngestAckResponse> ingest(
            @RequestParam(required = false) @Nullable String app,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) @Nullable String contentType,
            @RequestBody String rawBody,
            @RequestAttribute(CaptureDeviceTokenFilter.RESOLVED_IDENTITY_ATTR) CaptureDeviceIdentity identity) {
        return ApiResponse.ok(ingestService.ingest(identity, app, contentType, rawBody));
    }
}
