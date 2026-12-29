package com.familyos.capture.controller;

import com.familyos.capture.dto.CaptureDeviceCreateRequest;
import com.familyos.capture.dto.CaptureDeviceCreateResponse;
import com.familyos.capture.dto.CaptureDeviceResponse;
import com.familyos.capture.dto.CaptureNotificationResponse;
import com.familyos.capture.entity.CaptureStatus;
import com.familyos.capture.service.CaptureDeviceService;
import com.familyos.common.web.ApiResponse;
import com.familyos.common.web.PageResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 기기 관리 화면(JWT, architecture/53 §1.2·§1.4) — 로그인 필요(SecurityConfig 기본 anyRequest().authenticated()). */
@RestController
public class CaptureDeviceController {

    private final CaptureDeviceService deviceService;

    public CaptureDeviceController(CaptureDeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping("/api/v1/capture-devices")
    public ApiResponse<List<CaptureDeviceResponse>> list() {
        return ApiResponse.ok(deviceService.list());
    }

    @PostMapping("/api/v1/capture-devices")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CaptureDeviceCreateResponse> create(@Valid @RequestBody CaptureDeviceCreateRequest request) {
        return ApiResponse.ok(deviceService.create(request));
    }

    @DeleteMapping("/api/v1/capture-devices/{id}")
    public ApiResponse<Void> revoke(@PathVariable Long id) {
        deviceService.revoke(id);
        return ApiResponse.ok();
    }

    /** 받은 알림 목록 화면(§2) — status 생략 시 전체. */
    @GetMapping("/api/v1/capture-notifications")
    public ApiResponse<PageResponse<CaptureNotificationResponse>> notifications(
            @RequestParam(required = false) @Nullable CaptureStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(deviceService.notifications(status, page, size));
    }
}
