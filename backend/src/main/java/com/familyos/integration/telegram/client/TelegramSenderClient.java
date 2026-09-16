package com.familyos.integration.telegram.client;

import com.familyos.common.error.BusinessException;
import com.familyos.integration.telegram.TelegramSenderProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Map;

/**
 * family-os-telegram-sender 호출 — 본인 개인 텔레그램 계정으로 Hermes 봇과의 대화방에
 * 메시지 발신. connect/read timeout을 명시한다(problems/01_technical_debt_and_risks.md
 * P0-1과 동일한 원칙 — 새 외부/내부 서비스 호출에는 항상 timeout을 둔다).
 */
@Component
public class TelegramSenderClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

    private final TelegramSenderProperties props;
    private final RestClient restClient = RestClient.builder()
            .requestFactory(timeoutRequestFactory())
            .build();

    public TelegramSenderClient(TelegramSenderProperties props) {
        this.props = props;
    }

    public void send(String text) {
        try {
            restClient.post()
                    .uri(props.baseUrl() + "/send")
                    .header("X-Service-Token", props.serviceToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", text))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new BusinessException("텔레그램 발신 실패: " + e.getStatusCode().value());
        }
    }

    private static ClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        factory.setReadTimeout((int) READ_TIMEOUT.toMillis());
        return factory;
    }
}
