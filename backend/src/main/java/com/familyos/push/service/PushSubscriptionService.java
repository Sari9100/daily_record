package com.familyos.push.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.push.PushPayload;
import com.familyos.push.config.PushVapidProperties;
import com.familyos.push.dto.PushConfigResponse;
import com.familyos.push.dto.SubscribeRequest;
import com.familyos.push.dto.TestPushResponse;
import com.familyos.push.dto.UnsubscribeRequest;
import com.familyos.push.entity.PushKind;
import com.familyos.push.entity.PushSubscription;
import com.familyos.push.repository.PushSubscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** [P13~P16] 구독 등록·해제·테스트 전송, 설정 노출. */
@Service
@Transactional(readOnly = true)
public class PushSubscriptionService {

    private final PushSubscriptionRepository subscriptionRepository;
    private final PushSendService pushSendService;
    private final PushVapidProperties vapidProperties;

    public PushSubscriptionService(PushSubscriptionRepository subscriptionRepository, PushSendService pushSendService,
                                   PushVapidProperties vapidProperties) {
        this.subscriptionRepository = subscriptionRepository;
        this.pushSendService = pushSendService;
        this.vapidProperties = vapidProperties;
    }

    public PushConfigResponse config() {
        boolean enabled = vapidProperties.isEnabled();
        return new PushConfigResponse(enabled, enabled ? vapidProperties.publicKey() : null);
    }

    /** [P14] upsert — 같은 endpoint가 다시 등록되면(같은 기기, 다른 로그인) 소유자를 덮어쓴다. */
    @Transactional
    public void subscribe(SubscribeRequest request) {
        if (!"WEB".equals(request.kind())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "아직 지원하지 않아요");
        }
        AuthUser user = FamilyContext.require();
        String hash = sha256Hex(request.endpoint());
        String p256dh = request.keys() != null ? request.keys().p256dh() : null;
        String auth = request.keys() != null ? request.keys().auth() : null;

        PushSubscription existing = subscriptionRepository.findByEndpointHash(hash).orElse(null);
        if (existing != null) {
            existing.reassign(user.familyId(), user.personId(), p256dh, auth, request.userAgent());
        } else {
            subscriptionRepository.save(new PushSubscription(user.familyId(), user.personId(), PushKind.WEB,
                    request.endpoint(), hash, p256dh, auth, request.userAgent()));
        }
    }

    /** [P15] 본인 것이면 삭제. 없거나 본인 것이 아니어도 똑같이 성공(멱등·정보 노출 없음). */
    @Transactional
    public void unsubscribe(UnsubscribeRequest request) {
        AuthUser user = FamilyContext.require();
        String hash = sha256Hex(request.endpoint());
        subscriptionRepository.findByEndpointHash(hash)
                .filter(s -> s.getFamilyId().equals(user.familyId()) && s.getPersonId().equals(user.personId()))
                .ifPresent(subscriptionRepository::delete);
    }

    /** [P16] 디스패처를 거치지 않고 본인 구독 전부에 바로 보낸다. */
    @Transactional
    public TestPushResponse test() {
        AuthUser user = FamilyContext.require();
        PushSendService.SendResult result = pushSendService.sendToPerson(user.familyId(), user.personId(),
                new PushPayload("Family OS", "테스트 알림이에요 🔔", "/settings", "test"));
        return new TestPushResponse(result.sent(), result.failed());
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }
}
