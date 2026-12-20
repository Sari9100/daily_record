package com.familyos.push.crypto;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/** architecture/45 §4 — RFC 8292 VAPID: 공개키로 서명을 검증하고 aud/exp/sub를 확인한다. */
class VapidJwtTest {

    @Test
    void 서명을_만들고_공개키로_검증하면_통과하고_클레임이_맞다() {
        KeyPair kp = EcKeys.generateEphemeralKeyPair();
        Instant exp = Instant.now().plusSeconds(3600);
        String jwt = VapidJwt.create("https://push.example.net", "mailto:ops@example.com", exp,
                (ECPrivateKey) kp.getPrivate());

        assertThat(VapidJwt.verify(jwt, (ECPublicKey) kp.getPublic())).isTrue();

        String[] parts = jwt.split("\\.");
        assertThat(parts).hasSize(3);
        String header = decode(parts[0]);
        String payload = decode(parts[1]);
        assertThat(header).isEqualTo("{\"typ\":\"JWT\",\"alg\":\"ES256\"}");
        assertThat(payload).contains("\"aud\":\"https://push.example.net\"");
        assertThat(payload).contains("\"sub\":\"mailto:ops@example.com\"");
        assertThat(payload).contains("\"exp\":" + exp.getEpochSecond());
    }

    @Test
    void 다른_공개키로는_검증에_실패한다() {
        KeyPair kp = EcKeys.generateEphemeralKeyPair();
        KeyPair other = EcKeys.generateEphemeralKeyPair();
        String jwt = VapidJwt.create("https://push.example.net", "mailto:ops@example.com",
                Instant.now().plusSeconds(3600), (ECPrivateKey) kp.getPrivate());

        assertThat(VapidJwt.verify(jwt, (ECPublicKey) other.getPublic())).isFalse();
    }

    @Test
    void 변조된_서명은_검증에_실패한다() {
        KeyPair kp = EcKeys.generateEphemeralKeyPair();
        String jwt = VapidJwt.create("https://push.example.net", "mailto:ops@example.com",
                Instant.now().plusSeconds(3600), (ECPrivateKey) kp.getPrivate());
        String tampered = jwt.substring(0, jwt.length() - 4) + "abcd";

        assertThat(VapidJwt.verify(tampered, (ECPublicKey) kp.getPublic())).isFalse();
    }

    private String decode(String base64url) {
        return new String(Base64.getUrlDecoder().decode(pad(base64url)));
    }

    private String pad(String s) {
        int rem = s.length() % 4;
        return rem == 0 ? s : s + "====".substring(rem);
    }
}
