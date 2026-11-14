package com.familyos.integration.telegram.client;

import com.familyos.common.error.BusinessException;
import com.familyos.integration.telegram.TelegramSenderProperties;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;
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

    public long send(String text) {
        try {
            SendResult result = restClient.post()
                    .uri(props.baseUrl() + "/send")
                    .header("X-Service-Token", props.serviceToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", text))
                    .retrieve()
                    .body(SendResult.class);
            return result != null ? result.messageId() : 0L;
        } catch (RestClientResponseException e) {
            throw new BusinessException("텔레그램 발신 실패: " + e.getStatusCode().value());
        }
    }

    /** afterId(exclusive) 이후 도착한 메시지를 시간순으로 조회. */
    public List<TelegramMessage> fetchMessages(long afterId) {
        try {
            MessagesResult result = restClient.get()
                    .uri(props.baseUrl() + "/messages?afterId=" + afterId)
                    .header("X-Service-Token", props.serviceToken())
                    .retrieve()
                    .body(MessagesResult.class);
            return result != null && result.messages() != null ? result.messages() : List.of();
        } catch (RestClientResponseException e) {
            throw new BusinessException("텔레그램 메시지 조회 실패: " + e.getStatusCode().value());
        }
    }

    private record SendResult(boolean success, long messageId) {
    }

    private record MessagesResult(boolean success, @Nullable List<TelegramMessage> messages) {
    }

    /** telegram-sender가 반환하는 메시지 1건. */
    public record TelegramMessage(long id, String text, boolean fromMe, String sentAt) {
    }

    private static ClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        factory.setReadTimeout((int) READ_TIMEOUT.toMillis());
        return factory;
    }
}
