package com.familyos.capture.service;

import com.familyos.capture.dto.CaptureDeviceCreateRequest;
import com.familyos.capture.dto.CaptureDeviceCreateResponse;
import com.familyos.capture.dto.CaptureDeviceResponse;
import com.familyos.capture.entity.CaptureDevice;
import com.familyos.capture.repository.CaptureDeviceRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

/**
 * 기기 등록/목록/폐기(JWT 경로, architecture/53 §1.2·§1.4). 수신 API(device 토큰 경로)의
 * {@code CaptureIngestService}와는 신원 확인 경로가 다르다 — 이쪽은 로그인한 사람 본인의 기기만
 * 다룬다.
 */
@Service
@Transactional(readOnly = true)
public class CaptureDeviceService {

    private static final int TOKEN_BYTES = 32; // §1.4 — 32바이트 이상

    private final CaptureDeviceRepository deviceRepository;

    public CaptureDeviceService(CaptureDeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public List<CaptureDeviceResponse> list() {
        AuthUser user = FamilyContext.require();
        return deviceRepository.findByFamilyIdAndPersonId(user.familyId(), user.personId()).stream()
                .map(this::toResponse)
                .toList();
    }

    /** 토큰 평문은 이 응답에만 1회 노출(§1.4) — DB에는 해시만 저장. */
    @Transactional
    public CaptureDeviceCreateResponse create(CaptureDeviceCreateRequest request) {
        AuthUser user = FamilyContext.require();
        String rawToken = generateToken();
        CaptureDevice device = deviceRepository.save(new CaptureDevice(
                user.familyId(), user.personId(), request.name(), request.platform(), sha256Hex(rawToken)));
        return new CaptureDeviceCreateResponse(device.getId(), device.getName(), device.getPlatform(), rawToken);
    }

    /** 본인 기기만, 없거나 다른 사람 것이면 404로 숨긴다(VisibilityGuard와 같은 관례). */
    @Transactional
    public void revoke(Long deviceId) {
        AuthUser user = FamilyContext.require();
        CaptureDevice device = deviceRepository.findByIdAndFamilyIdAndPersonId(deviceId, user.familyId(), user.personId())
                .orElseThrow(() -> NotFoundException.of("기기", deviceId));
        device.revoke(Instant.now());
    }

    private CaptureDeviceResponse toResponse(CaptureDevice device) {
        return new CaptureDeviceResponse(device.getId(), device.getName(), device.getPlatform(),
                device.getLastSeenAt(), device.isRevoked(), device.getCreatedAt());
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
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
