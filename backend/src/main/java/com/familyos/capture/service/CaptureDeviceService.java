package com.familyos.capture.service;

import com.familyos.capture.dto.CaptureDeviceCreateRequest;
import com.familyos.capture.dto.CaptureDeviceCreateResponse;
import com.familyos.capture.dto.CaptureDeviceResponse;
import com.familyos.capture.dto.CaptureNotificationResponse;
import com.familyos.capture.entity.CaptureDevice;
import com.familyos.capture.entity.CaptureStatus;
import com.familyos.capture.repository.CaptureDeviceRepository;
import com.familyos.capture.repository.CaptureNotificationRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.NotFoundException;
import com.familyos.common.web.PageResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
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
 * 기기 등록/목록/폐기 + 받은 알림 목록(JWT 경로, architecture/53 §1.2·§1.4). 수신 API(device 토큰
 * 경로)의 {@code CaptureIngestService}와는 신원 확인 경로가 다르다 — 이쪽은 로그인한 사람 본인의
 * 기기와 그 가족의 알림만 다룬다. §1.2가 컨트롤러·서비스를 각 2개로 못박아 두어, "받은 알림 목록
 * 화면"(§2)의 읽기 전용 조회도 새 서비스/컨트롤러를 만들지 않고 이 클래스·{@code CaptureDeviceController}에
 * 둔다(임의 결정).
 */
@Service
@Transactional(readOnly = true)
public class CaptureDeviceService {

    private static final int TOKEN_BYTES = 32; // §1.4 — 32바이트 이상

    private final CaptureDeviceRepository deviceRepository;
    private final CaptureNotificationRepository notificationRepository;

    public CaptureDeviceService(CaptureDeviceRepository deviceRepository,
                                CaptureNotificationRepository notificationRepository) {
        this.deviceRepository = deviceRepository;
        this.notificationRepository = notificationRepository;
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

    /** 받은 알림 목록 화면(§2) — 가족 전체, 최신순, 선택적 상태 필터. */
    public PageResponse<CaptureNotificationResponse> notifications(@Nullable CaptureStatus status, int page, int size) {
        AuthUser user = FamilyContext.require();
        var pageable = PageRequest.of(page, size);
        var result = status == null
                ? notificationRepository.findByFamilyIdOrderByReceivedAtDesc(user.familyId(), pageable)
                : notificationRepository.findByFamilyIdAndStatusOrderByReceivedAtDesc(user.familyId(), status, pageable);
        return PageResponse.from(result, n -> new CaptureNotificationResponse(
                n.getId(), n.getAppCode(), n.getTitle(), n.getSubtitle(), n.getBody(), n.getReceivedAt(), n.getStatus()));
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
