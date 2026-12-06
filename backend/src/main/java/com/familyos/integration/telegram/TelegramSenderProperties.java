package com.familyos.integration.telegram;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * family-os-telegram-sender(별도 Node/GramJS 서비스) 연동 설정.
 *
 * @param baseUrl 내부 서비스 주소(.env TELEGRAM_SENDER_BASE_URL, 기본 컨테이너명 DNS)
 * @param serviceToken 내부 인증 토큰(.env TELEGRAM_SENDER_SERVICE_TOKEN)
 * @param ownerPersonId 텔레그램 세션 주인 person id(.env TELEGRAM_SENDER_OWNER_PERSON_ID, S2 임시 조치
 *                       — problems/14 C1). 미설정이면 모든 사람에게 404(의도된 안전 기본값).
 */
@ConfigurationProperties(prefix = "telegram-sender")
public record TelegramSenderProperties(String baseUrl, String serviceToken, @Nullable Long ownerPersonId) {

    public boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank() && serviceToken != null && !serviceToken.isBlank();
    }
}
