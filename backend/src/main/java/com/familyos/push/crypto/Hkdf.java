package com.familyos.push.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * RFC 5869 HKDF(HMAC-SHA256). 이 레포에서 쓰는 모든 길이(32·16·12바이트)가 해시 출력(32바이트) 이하라
 * {@code expand}는 1회 반복(T(1))만 구현한다 — 여러 블록을 이어 붙이는 일반형은 필요 없다.
 */
public final class Hkdf {

    private static final String HMAC_ALG = "HmacSHA256";

    private Hkdf() {
    }

    /** HKDF-Extract(salt, ikm) = HMAC-Hash(key=salt, message=ikm). */
    public static byte[] extract(byte[] salt, byte[] ikm) {
        return hmac(salt, ikm);
    }

    /** HKDF-Expand(prk, info, length), length &lt;= 32(SHA-256 출력)만 지원. */
    public static byte[] expand(byte[] prk, byte[] info, int length) {
        if (length > 32) {
            throw new IllegalArgumentException("이 HKDF 구현은 32바이트를 넘는 길이를 지원하지 않습니다.");
        }
        byte[] input = new byte[info.length + 1];
        System.arraycopy(info, 0, input, 0, info.length);
        input[info.length] = 0x01;
        byte[] t1 = hmac(prk, input);
        return Arrays.copyOf(t1, length);
    }

    private static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(key, HMAC_ALG));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC 계산 실패", e);
        }
    }
}
