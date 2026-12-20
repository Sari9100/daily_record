package com.familyos.push.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Base64;

/**
 * RFC 8292 VAPID(architecture/45 P5) — ES256 JWT({@code aud}=수신 엔드포인트 origin, {@code exp},
 * {@code sub}). {@code java.security.Signature}("SHA256withECDSA")는 DER 서명만 내므로
 * {@link Ecdsa#derToJose}로 raw r‖s(JOSE)로 바꾼다. 필드가 3개뿐인 고정 모양이라 Jackson 없이 직접
 * 문자열로 짠다(새 의존성 없음, P5).
 */
public final class VapidJwt {

    private static final String HEADER = "{\"typ\":\"JWT\",\"alg\":\"ES256\"}";

    private VapidJwt() {
    }

    public static String create(String audience, String subject, Instant expiresAt, ECPrivateKey privateKey) {
        String header = base64Url(HEADER);
        String payload = base64Url(payloadJson(audience, subject, expiresAt));
        String signingInput = header + "." + payload;
        byte[] der = sign(signingInput.getBytes(StandardCharsets.US_ASCII), privateKey);
        byte[] raw = Ecdsa.derToJose(der, 32);
        return signingInput + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    /** [VapidJwtTest] 공개키로 서명 검증 — raw(JOSE) 서명을 DER로 바꿔 {@link Signature}에 넘긴다. */
    public static boolean verify(String jwt, ECPublicKey publicKey) {
        String[] parts = jwt.split("\\.");
        if (parts.length != 3) {
            return false;
        }
        byte[] raw = EcKeys.base64UrlDecode(parts[2]);
        byte[] der = Ecdsa.joseToDer(raw, 32);
        String signingInput = parts[0] + "." + parts[1];
        try {
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initVerify(publicKey);
            sig.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return sig.verify(der);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static String payloadJson(String audience, String subject, Instant expiresAt) {
        return "{\"aud\":\"" + escape(audience) + "\",\"exp\":" + expiresAt.getEpochSecond()
                + ",\"sub\":\"" + escape(subject) + "\"}";
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static byte[] sign(byte[] data, ECPrivateKey privateKey) {
        try {
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initSign(privateKey);
            sig.update(data);
            return sig.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("VAPID 서명 실패", e);
        }
    }

    private static String base64Url(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
}
