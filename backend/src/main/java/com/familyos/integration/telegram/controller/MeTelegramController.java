package com.familyos.integration.telegram.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.integration.telegram.dto.TelegramLinkRequest;
import com.familyos.integration.telegram.dto.TelegramSendRequest;
import com.familyos.integration.telegram.service.TelegramSenderService;
import com.familyos.integration.telegram.service.TelegramService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
     *  TelegramSendWidget 용 — features/03_phase2_telegram_send_design.md 참고). */
    @PostMapping("/send")
    public ApiResponse<Void> send(@Valid @RequestBody TelegramSendRequest request) {
        senderService.send(request.text());
        return ApiResponse.ok();
    }
}
