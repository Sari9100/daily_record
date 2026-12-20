package com.familyos.push.service;

import com.familyos.push.PushPayload;
import com.familyos.push.config.PushVapidProperties;
import com.familyos.push.crypto.EcKeys;
import com.familyos.push.crypto.VapidJwt;
import com.familyos.push.crypto.WebPushEncryptor;
import com.familyos.push.entity.PushSubscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.time.Instant;

/**
 * [P5] 구독 1건에 실제로 HTTP POST를 보낸다 — RFC 8291(본문 암호화) + RFC 8292(VAPID 인증 헤더),
 * {@code java.net.http.HttpClient}만 쓴다(새 의존성 없음). 연결 5초·요청 10초 타임아웃.
 *
 * <p><b>로그에 비밀값을 남기지 않는다</b>(P8 자가 확인 ③) — 실패 로그는 endpoint의 호스트만 남기고,
 * 알림 본문·VAPID 개인키·구독 키는 절대 로그에 쓰지 않는다.
 */
@Component
public class WebPushSender {

    private static final Logger log = LoggerFactory.getLogger(WebPushSender.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    /** RFC 8292는 24시간 이내를 권장하지만, 스펙 P5는 12시간 이내로 더 보수적으로 둔다. */
    private static final long VAPID_TTL_SECONDS = 12 * 3600L;
    private static final String PUSH_TTL_SECONDS = "86400";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper objectMapper;
    private final PushVapidProperties vapidProperties;

    public WebPushSender(ObjectMapper objectMapper, PushVapidProperties vapidProperties) {
        this.objectMapper = objectMapper;
        this.vapidProperties = vapidProperties;
    }

    public enum Outcome {
        SUCCESS,
        /** 404/410 — 구독이 더는 유효하지 않다. 호출부가 삭제한다. */
        GONE,
        FAILURE
    }

    public Outcome send(PushSubscription subscription, PushPayload payload) {
        if (!vapidProperties.isEnabled()) {
            return Outcome.FAILURE;
        }
        String endpoint = subscription.getEndpoint();
        try {
            byte[] body = encryptBody(subscription, payload);
            String audience = originOf(endpoint);
            String jwt = VapidJwt.create(audience, vapidProperties.subject(),
                    Instant.now().plusSeconds(VAPID_TTL_SECONDS), vapidProperties.privateKeyObject());
            String authHeader = "vapid t=" + jwt + ", k=" + vapidProperties.publicKey();

            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Authorization", authHeader)
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("TTL", PUSH_TTL_SECONDS)
                    .header("Urgency", "normal")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();

            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            if (status == 404 || status == 410) {
                return Outcome.GONE;
            }
            if (status >= 200 && status < 300) {
                return Outcome.SUCCESS;
            }
            log.warn("웹 푸시 전송 실패: endpointHost={}, status={}", hostOf(endpoint), status);
            return Outcome.FAILURE;
        } catch (Exception e) {
            log.warn("웹 푸시 전송 실패: endpointHost={}, error={}", hostOf(endpoint), e.getClass().getSimpleName());
            return Outcome.FAILURE;
        }
    }

    private byte[] encryptBody(PushSubscription subscription, PushPayload payload) {
        String json = objectMapper.writeValueAsString(payload);
        ECPublicKey receiverKey = EcKeys.publicKeyFromUncompressed(
                EcKeys.base64UrlDecode(subscription.getP256dh()));
        byte[] authSecret = EcKeys.base64UrlDecode(subscription.getAuth());
        return WebPushEncryptor.encrypt(receiverKey, authSecret, json.getBytes(StandardCharsets.UTF_8));
    }

    private String originOf(String endpoint) {
        URI uri = URI.create(endpoint);
        int port = uri.getPort();
        return uri.getScheme() + "://" + uri.getHost() + (port == -1 ? "" : ":" + port);
    }

    private String hostOf(String endpoint) {
        try {
            return URI.create(endpoint).getHost();
        } catch (RuntimeException e) {
            return "?";
        }
    }
}
