package com.familyos.push.crypto;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * P-256(secp256r1) 키 변환(architecture/45 P5). 웹 푸시 구독 키·VAPID 키는 base64url 원시 바이트
 * (비압축 점 65바이트 "0x04‖X‖Y", 스칼라 32바이트)로 오가므로, JDK {@code java.security} 객체로/에서
 * 직접 변환한다 — 새 의존성 없음.
 */
public final class EcKeys {

    private static final String CURVE = "secp256r1";

    private EcKeys() {
    }

    public static ECParameterSpec p256Params() {
        try {
            AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
            params.init(new ECGenParameterSpec(CURVE));
            return params.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("P-256 파라미터를 불러올 수 없습니다.", e);
        }
    }

    /** 65바이트 비압축 점(0x04‖X‖Y) → {@link ECPublicKey}. */
    public static ECPublicKey publicKeyFromUncompressed(byte[] raw) {
        if (raw.length != 65 || raw[0] != 0x04) {
            throw new IllegalArgumentException("P-256 공개키는 65바이트 비압축 점(0x04 prefix)이어야 합니다.");
        }
        byte[] x = Arrays.copyOfRange(raw, 1, 33);
        byte[] y = Arrays.copyOfRange(raw, 33, 65);
        ECPoint point = new ECPoint(new BigInteger(1, x), new BigInteger(1, y));
        try {
            KeyFactory kf = KeyFactory.getInstance("EC");
            return (ECPublicKey) kf.generatePublic(new ECPublicKeySpec(point, p256Params()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("EC 공개키 생성 실패", e);
        }
    }

    /** {@link ECPublicKey} → 65바이트 비압축 점(0x04‖X‖Y), X·Y 각각 32바이트로 좌측 0패딩. */
    public static byte[] encodeUncompressed(ECPublicKey key) {
        byte[] x = toFixedLength(key.getW().getAffineX(), 32);
        byte[] y = toFixedLength(key.getW().getAffineY(), 32);
        byte[] out = new byte[65];
        out[0] = 0x04;
        System.arraycopy(x, 0, out, 1, 32);
        System.arraycopy(y, 0, out, 33, 32);
        return out;
    }

    /** 32바이트 원시 스칼라(d) → {@link ECPrivateKey}. */
    public static ECPrivateKey privateKeyFromRaw(byte[] d) {
        BigInteger s = new BigInteger(1, d);
        try {
            KeyFactory kf = KeyFactory.getInstance("EC");
            return (ECPrivateKey) kf.generatePrivate(new ECPrivateKeySpec(s, p256Params()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("EC 개인키 생성 실패", e);
        }
    }

    /** {@link ECPrivateKey} → 32바이트 원시 스칼라(d), 좌측 0패딩. */
    public static byte[] encodePrivateScalar(ECPrivateKey key) {
        return toFixedLength(key.getS(), 32);
    }

    /** 운영 경로 — 메시지마다 새 임시 키쌍(ECDH as 측). */
    public static KeyPair generateEphemeralKeyPair() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
            kpg.initialize(new ECGenParameterSpec(CURVE));
            return kpg.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("임시 EC 키쌍 생성 실패", e);
        }
    }

    private static byte[] toFixedLength(BigInteger value, int length) {
        byte[] raw = value.toByteArray(); // 부호 바이트(0x00)가 앞에 붙거나, 선행 0이 잘려 짧을 수 있다.
        if (raw.length == length) {
            return raw;
        }
        byte[] out = new byte[length];
        if (raw.length > length) {
            System.arraycopy(raw, raw.length - length, out, 0, length);
        } else {
            System.arraycopy(raw, 0, out, length - raw.length, raw.length);
        }
        return out;
    }

    /** 패딩 없는 base64url 문자열도 허용(끝에 '='를 채워 디코딩). */
    public static byte[] base64UrlDecode(String s) {
        String padded = s;
        int rem = s.length() % 4;
        if (rem != 0) {
            padded = s + "====".substring(rem);
        }
        return Base64.getUrlDecoder().decode(padded);
    }

    public static String base64UrlEncode(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
