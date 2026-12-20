package com.familyos.push.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.push.dto.PushConfigResponse;
import com.familyos.push.dto.SubscribeRequest;
import com.familyos.push.dto.TestPushResponse;
import com.familyos.push.dto.UnsubscribeRequest;
import com.familyos.push.service.PushSubscriptionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** [P13~P16] 푸시 구독 API. 전부 로그인 필요(SecurityConfig 기본 anyRequest().authenticated()). */
@RestController
public class PushSubscriptionController {

    private final PushSubscriptionService service;

    public PushSubscriptionController(PushSubscriptionService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/push/config")
    public ApiResponse<PushConfigResponse> config() {
        return ApiResponse.ok(service.config());
    }

    @PostMapping("/api/v1/me/push-subscriptions")
    public ApiResponse<Void> subscribe(@Valid @RequestBody SubscribeRequest request) {
        service.subscribe(request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/api/v1/me/push-subscriptions")
    public ApiResponse<Void> unsubscribe(@Valid @RequestBody UnsubscribeRequest request) {
        service.unsubscribe(request);
        return ApiResponse.ok();
    }

    @PostMapping("/api/v1/me/push-subscriptions/test")
    public ApiResponse<TestPushResponse> test() {
        return ApiResponse.ok(service.test());
    }
}
