package com.familyos.integration.telegram.dto;

import jakarta.validation.constraints.NotBlank;

/** 본인 개인 텔레그램 계정으로 발신할 메시지 본문. */
public record TelegramSendRequest(
        @NotBlank String text
) {
}
