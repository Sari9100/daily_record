package com.familyos.push.crypto;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;

/**
 * RFC 8291(웹 푸시 메시지 암호화, {@code aes128gcm}) — architecture/45 P5.
 *
 * <p>순서: ECDH(P-256, 임시 "as" 키쌍 ↔ 구독자 "ua" 공개키) → HKDF-SHA256 2단계(먼저 auth_secret으로
 * ikm을 뽑고, 그다음 메시지별 salt로 실제 CEK·nonce를 뽑는다) → AES-128-GCM. 레코드 크기는 항상
 * {@value #RECORD_SIZE}(단일 레코드만 다룬다 — 푸시 본문은 이보다 훨씬 작다).
 *
 * <p>salt와 임시 키쌍을 주입하는 오버로드를 따로 둬서 RFC 8291 §5(Appendix A) 예시값으로 재현
 * 가능하게 한다({@code WebPushEncryptionTest}). 새 의존성 없이 JDK({@code java.security},
 * {@code javax.crypto})만 쓴다.
 */
public final class WebPushEncryptor {

    public static final int RECORD_SIZE = 4096;

    private static final byte[] KEY_INFO_PREFIX = "WebPush: info\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] CEK_INFO = "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] NONCE_INFO = "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PADDING_DELIMITER = {0x02};

    private WebPushEncryptor() {
    }

    /** 운영 경로 — salt·임시 키쌍을 새로 만든다. */
    public static byte[] encrypt(ECPublicKey receiverPublicKey, byte[] authSecret, byte[] plaintext) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        KeyPair ephemeral = EcKeys.generateEphemeralKeyPair();
        return encrypt(receiverPublicKey, authSecret, plaintext, salt, ephemeral);
    }

    /** [P5] 테스트 경로 — salt·임시 키쌍을 주입해 RFC 8291 §5 예시값을 그대로 재현한다. */
    public static byte[] encrypt(ECPublicKey receiverPublicKey, byte[] authSecret, byte[] plaintext,
                                 byte[] salt, KeyPair ephemeralKeyPair) {
        try {
            byte[] uaPublicRaw = EcKeys.encodeUncompressed(receiverPublicKey);
            byte[] asPublicRaw = EcKeys.encodeUncompressed((ECPublicKey) ephemeralKeyPair.getPublic());

            byte[] ecdhSecret = ecdh((ECPrivateKey) ephemeralKeyPair.getPrivate(), receiverPublicKey);

            byte[] prkKey = Hkdf.extract(authSecret, ecdhSecret);
            byte[] keyInfo = concat(KEY_INFO_PREFIX, uaPublicRaw, asPublicRaw);
            byte[] ikm = Hkdf.expand(prkKey, keyInfo, 32);

            byte[] prk = Hkdf.extract(salt, ikm);
            byte[] cek = Hkdf.expand(prk, CEK_INFO, 16);
            byte[] nonce = Hkdf.expand(prk, NONCE_INFO, 12);

            byte[] padded = concat(plaintext, PADDING_DELIMITER);
            byte[] ciphertext = aesGcmEncrypt(cek, nonce, padded);

            byte[] header = header(salt, RECORD_SIZE, asPublicRaw);
            return concat(header, ciphertext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("웹 푸시 암호화 실패", e);
        }
    }

    private static byte[] ecdh(ECPrivateKey localPrivate, ECPublicKey remotePublic) throws GeneralSecurityException {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(localPrivate);
        ka.doPhase(remotePublic, true);
        return ka.generateSecret();
    }

    private static byte[] aesGcmEncrypt(byte[] key, byte[] nonce, byte[] plaintext) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher.doFinal(plaintext);
    }

    /** RFC 8188 §2.1 헤더: salt(16) ‖ record_size(4, big-endian) ‖ keyid_len(1) ‖ keyid. */
    private static byte[] header(byte[] salt, int recordSize, byte[] keyId) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(salt);
        out.write((recordSize >>> 24) & 0xFF);
        out.write((recordSize >>> 16) & 0xFF);
        out.write((recordSize >>> 8) & 0xFF);
        out.write(recordSize & 0xFF);
        out.write(keyId.length);
        out.writeBytes(keyId);
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] p : parts) {
            total += p.length;
        }
        byte[] out = new byte[total];
        int offset = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, offset, p.length);
            offset += p.length;
        }
        return out;
    }
}
