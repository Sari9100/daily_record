package com.familyos.capture.security;

import com.familyos.capture.entity.CaptureDevice;
import com.familyos.capture.repository.CaptureDeviceRepository;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;

/**
 * 기기 토큰({@code X-Capture-Device-Token}) → {@link CaptureDeviceIdentity} (architecture/53 §1.4).
 *
 * <p>{@link CaptureDeviceTokenFilter}에서만 호출된다. 이 필터는 Spring MVC 디스패치 이전에 동작해
 * {@code @ExceptionHandler}를 타지 않으므로(D7), 여기서 던지는 {@link BusinessException}은 호출부인
 * 필터가 직접 잡아 JSON으로 써야 한다 — 이 리졸버 자체는 응답을 쓰지 않는다.
 */
@Component
public class CaptureDeviceIdentityResolver {

    private final CaptureDeviceRepository deviceRepository;

    public CaptureDeviceIdentityResolver(CaptureDeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    /** 해시 계산 → 조회 → revoked/not-found는 401(reason 포함)로 던짐 → 성공 시 last_seen_at 갱신. */
    public CaptureDeviceIdentity resolve(String rawToken) {
        String hash = sha256Hex(rawToken);
        CaptureDevice device = deviceRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHENTICATED, "유효한 기기 토큰이 아닙니다.", "TOKEN_INVALID"));
        if (device.isRevoked()) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED, "폐기된 기기 토큰입니다.", "TOKEN_REVOKED");
        }
        device.markSeen(Instant.now());
        deviceRepository.save(device);
        return new CaptureDeviceIdentity(device.getId(), device.getFamilyId(), device.getPersonId());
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
