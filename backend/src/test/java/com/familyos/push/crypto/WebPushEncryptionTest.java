package com.familyos.push.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * architecture/45 §4 — RFC 8291 §5/Appendix A("A Detailed Example")의 실제 예시값으로 암호문 바이트가
 * 일치하는지 검증한다. salt·임시("as") 키쌍을 주입해 결정적으로 재현한다(P5).
 */
class WebPushEncryptionTest {

    @Test
    void RFC8291_예시값으로_암호문_바이트가_일치한다() {
        ECPublicKey uaPublic = EcKeys.publicKeyFromUncompressed(EcKeys.base64UrlDecode(
                "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4"));
        ECPrivateKey asPrivate = EcKeys.privateKeyFromRaw(EcKeys.base64UrlDecode(
                "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"));
        ECPublicKey asPublic = EcKeys.publicKeyFromUncompressed(EcKeys.base64UrlDecode(
                "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"));
        byte[] authSecret = EcKeys.base64UrlDecode("BTBZMqHH6r4Tts7J_aSIgg");
        byte[] salt = EcKeys.base64UrlDecode("DGv6ra1nlYgDCS1FRnbzlw");
        byte[] plaintext = "When I grow up, I want to be a watermelon".getBytes(StandardCharsets.US_ASCII);

        KeyPair ephemeral = new KeyPair(asPublic, asPrivate);
        byte[] body = WebPushEncryptor.encrypt(uaPublic, authSecret, plaintext, salt, ephemeral);

        String expected = "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27ml"
                + "mlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPT"
                + "pK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN";
        assertThat(EcKeys.base64UrlEncode(body)).isEqualTo(expected);
    }

    @Test
    void 비압축_공개키_왕복_인코딩은_원래_점을_보존한다() {
        KeyPair kp = EcKeys.generateEphemeralKeyPair();
        byte[] raw = EcKeys.encodeUncompressed((ECPublicKey) kp.getPublic());
        assertThat(raw).hasSize(65);
        assertThat(raw[0]).isEqualTo((byte) 0x04);
        ECPublicKey roundTrip = EcKeys.publicKeyFromUncompressed(raw);
        assertThat(roundTrip.getW().getAffineX()).isEqualTo(((ECPublicKey) kp.getPublic()).getW().getAffineX());
        assertThat(roundTrip.getW().getAffineY()).isEqualTo(((ECPublicKey) kp.getPublic()).getW().getAffineY());
    }
}
