package com.familyos.assistant.controller;

import com.familyos.assistant.dto.AssistantMessageResponse;
import com.familyos.assistant.dto.AssistantStatusResponse;
import com.familyos.assistant.dto.ChatRequest;
import com.familyos.assistant.service.AssistantService;
import com.familyos.common.web.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 앱 채팅(architecture/23 §4.2). JWT 인증(로그인한 사람 기준) — family_id/person_id 는 토큰에서만.
 */
@RestController
@RequestMapping("/api/v1/me/assistant")
public class AssistantController {

    private final AssistantService assistantService;

    public AssistantController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @GetMapping("/status")
    public ApiResponse<AssistantStatusResponse> status() {
        return ApiResponse.ok(assistantService.status());
    }

    @GetMapping("/messages")
    public ApiResponse<List<AssistantMessageResponse>> messages(
            @RequestParam(required = false) @Nullable Long beforeId,
            @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(assistantService.messages(beforeId, limit));
    }

    /**
     * {@code text/event-stream}. nginx/Cloudflare 가 버퍼링·유휴 타임아웃으로 묶지 않도록
     * {@code X-Accel-Buffering: no} + {@code Cache-Control: no-cache} 를 직접 얹는다(architecture/23 §4.2 — nginx 설정은 바꾸지 않음).
     */
    @PostMapping("/chat")
    public SseEmitter chat(@Valid @RequestBody ChatRequest request, HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        return assistantService.chat(request.text());
    }

    @PostMapping("/conversations/new")
    public ApiResponse<Void> newConversation() {
        assistantService.newConversation();
        return ApiResponse.ok();
    }
}
