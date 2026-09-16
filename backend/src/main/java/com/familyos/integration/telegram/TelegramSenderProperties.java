package com.familyos.integration.telegram;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * family-os-telegram-sender(별도 Node/GramJS 서비스) 연동 설정.
 *
 * @param baseUrl 내부 서비스 주소(.env TELEGRAM_SENDER_BASE_URL, 기본 컨테이너명 DNS)
 * @param serviceToken 내부 인증 토큰(.env TELEGRAM_SENDER_SERVICE_TOKEN)
 */
@ConfigurationProperties(prefix = "telegram-sender")
public record TelegramSenderProperties(String baseUrl, String serviceToken) {

    public boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank() && serviceToken != null && !serviceToken.isBlank();
    }
}
