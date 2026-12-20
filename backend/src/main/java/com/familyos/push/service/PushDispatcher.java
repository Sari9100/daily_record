package com.familyos.push.service;

import com.familyos.notification.entity.Notification;
import com.familyos.push.PushLinks;
import com.familyos.push.PushPayload;
import com.familyos.push.config.PushVapidProperties;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * [P6] 15초마다 아직 안 보낸 알림을 오래된 순으로 최대 100건 가져와 보낸다. "먼저 표시, 그다음 전송"
 * 순서(최대 1회 전달)는 {@link NotificationPushMarker}가 별도 트랜잭션으로 보장한다 — 여기서는 그 결과를
 * 받아 받는 사람의 구독 전부로 {@link PushSendService}를 통해 보내기만 한다.
 */
@Component
public class PushDispatcher {

    private static final Logger log = LoggerFactory.getLogger(PushDispatcher.class);
    private static final int BATCH_SIZE = 100;

    private final NotificationPushMarker pushMarker;
    private final PushSendService pushSendService;
    private final PushVapidProperties vapidProperties;
    private final ObjectMapper objectMapper;

    public PushDispatcher(NotificationPushMarker pushMarker, PushSendService pushSendService,
                          PushVapidProperties vapidProperties, ObjectMapper objectMapper) {
        this.pushMarker = pushMarker;
        this.pushSendService = pushSendService;
        this.vapidProperties = vapidProperties;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 15_000)
    public void dispatch() {
        if (!vapidProperties.isEnabled()) {
            return;
        }
        List<Notification> due = pushMarker.markDueAsPushed(BATCH_SIZE);
        for (Notification n : due) {
            try {
                pushSendService.sendToPerson(n.getFamilyId(), n.getRecipientPersonId(), payloadOf(n));
            } catch (RuntimeException e) {
                // [P8] 로그에 본문을 남기지 않는다 — id와 타입만.
                log.warn("알림 푸시 처리 실패: notificationId={}, type={}", n.getId(), n.getType(), e);
            }
        }
    }

    private PushPayload payloadOf(Notification n) {
        JsonNode payload = parsePayload(n.getPayloadJson());
        String message = textField(payload, "message", "");
        String detail = stringField(payload, "detail");
        String targetType = stringField(payload, "targetType");
        Long targetId = longField(payload, "targetId");
        String body = detail != null ? message + "\n" + detail : message;
        String url = PushLinks.urlFor(n.getType(), n.getTransactionId(), targetType, targetId);
        return new PushPayload("Family OS", body, url, "n-" + n.getId());
    }

    private JsonNode parsePayload(@Nullable String payloadJson) {
        if (payloadJson == null) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(payloadJson);
        } catch (RuntimeException e) {
            return objectMapper.createObjectNode();
        }
    }

    private String textField(JsonNode payload, String field, String fallback) {
        JsonNode v = payload.get(field);
        return v == null || v.isNull() ? fallback : v.asString();
    }

    private @Nullable String stringField(JsonNode payload, String field) {
        JsonNode v = payload.get(field);
        return v == null || v.isNull() ? null : v.asString();
    }

    private @Nullable Long longField(JsonNode payload, String field) {
        JsonNode v = payload.get(field);
        return v == null || v.isNull() ? null : v.asLong();
    }
}
