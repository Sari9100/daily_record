package com.familyos.integration.telegram.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.integration.telegram.dto.TelegramLinkRequest;
import com.familyos.integration.telegram.dto.TelegramSendRequest;
import com.familyos.integration.telegram.service.TelegramSenderService;
import com.familyos.integration.telegram.service.TelegramService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 본인 텔레그램 계정 연결/해제 (JWT 인증). 연결 후 Hermes 가 그 telegram_user_id 로 본인을 대행할 수 있다.
 */
@RestController
@RequestMapping("/api/v1/me/telegram")
public class MeTelegramController {

    private final TelegramService telegramService;
    private final TelegramSenderService senderService;

    public MeTelegramController(TelegramService telegramService, TelegramSenderService senderService) {
        this.telegramService = telegramService;
        this.senderService = senderService;
    }

    @PostMapping
    public ApiResponse<Void> link(@Valid @RequestBody TelegramLinkRequest request) {
        telegramService.link(request.telegramUserId());
        return ApiResponse.ok();
    }

    @DeleteMapping
    public ApiResponse<Void> unlink() {
        telegramService.unlink();
        return ApiResponse.ok();
    }

    /** 본인 개인 텔레그램 계정으로 Hermes 봇과의 대화방에 메시지 발신(스탠바이 대시보드
     *  TelegramSendWidget 용 — features/03_phase2_telegram_send_design.md 참고).
     *  반환된 messageId를 /messages?afterId= 로 넘기면 이 요청 이후 응답만 조회할 수 있다. */
    @PostMapping("/send")
    public ApiResponse<TelegramSendResponse> send(@Valid @RequestBody TelegramSendRequest request) {
        long messageId = senderService.send(request.text());
        return ApiResponse.ok(new TelegramSendResponse(messageId));
    }

    /** afterId(exclusive) 이후 도착한 메시지(내 발신+Hermes 응답, 시간순) 조회. */
    @GetMapping("/messages")
    public ApiResponse<List<TelegramMessageResponse>> messages(
            @RequestParam(defaultValue = "0") long afterId) {
        List<TelegramMessageResponse> result = senderService.fetchMessages(afterId).stream()
                .map(m -> new TelegramMessageResponse(m.id(), m.text(), m.fromMe(), m.sentAt()))
                .toList();
        return ApiResponse.ok(result);
    }

    public record TelegramSendResponse(long messageId) {
    }

    public record TelegramMessageResponse(long id, String text, boolean fromMe, String sentAt) {
    }
}
