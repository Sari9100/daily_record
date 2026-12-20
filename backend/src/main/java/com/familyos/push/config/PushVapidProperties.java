package com.familyos.push.config;

import com.familyos.push.crypto.EcKeys;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.security.interfaces.ECPrivateKey;

/**
 * VAPID 키(architecture/45 P4, .env) — {@code PUSH_VAPID_PUBLIC_KEY}(base64url, 65바이트 비압축
 * P-256 공개키), {@code PUSH_VAPID_PRIVATE_KEY}(base64url, 32바이트 d), {@code PUSH_VAPID_SUBJECT}
 * ({@code mailto:} 또는 {@code https://} URL). 셋 중 하나라도 비어 있으면 푸시 전체를 끈다({@link #isEnabled})
 * — 나머지 기능은 그대로 동작한다.
 *
 * @param publicKey  base64url, 65바이트 비압축 P-256 공개키 — {@code Authorization: vapid ... k=} 그대로 쓴다.
 * @param privateKey base64url, 32바이트 d(스칼라) — 로그·응답에 절대 노출하지 않는다.
 * @param subject    {@code mailto:} 또는 {@code https://}, JWT {@code sub} 클레임.
 */
@ConfigurationProperties(prefix = "familyos.push.vapid")
public record PushVapidProperties(@Nullable String publicKey, @Nullable String privateKey, @Nullable String subject) {

    public boolean isEnabled() {
        return notBlank(publicKey) && notBlank(privateKey) && notBlank(subject);
    }

    /** {@link #isEnabled()}가 true일 때만 호출할 것. */
    public ECPrivateKey privateKeyObject() {
        return EcKeys.privateKeyFromRaw(EcKeys.base64UrlDecode(privateKey));
    }

    private static boolean notBlank(@Nullable String s) {
        return s != null && !s.isBlank();
    }
}
