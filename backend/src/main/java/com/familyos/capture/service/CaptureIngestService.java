package com.familyos.capture.service;

import com.familyos.capture.dto.CaptureIngestAckResponse;
import com.familyos.capture.dto.CaptureNotificationPayload;
import com.familyos.capture.entity.CaptureAppCode;
import com.familyos.capture.entity.CaptureNotification;
import com.familyos.capture.entity.CaptureStatus;
import com.familyos.capture.repository.CaptureNotificationRepository;
import com.familyos.capture.security.CaptureDeviceIdentity;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * 폰에서 보낸 알림 원문을 받아 저장한다(architecture/53 §1.3·§1.6). 1단계는 재수신 판별만 "처리"하고
 * 그 외(파싱·가계부 등록)는 전혀 하지 않는다 — {@link CaptureStatus#RECEIVED}/{@link CaptureStatus#DUPLICATE}
 * 만 실제로 쓴다.
 *
 * <p><b>인증번호 알림(§1.3 마지막 항목)은 DB에도 로그에도 남기지 않는다</b> — 저장·로그 전에 먼저
 * 걸러서 즉시 반환한다(이 클래스 안에서 제목/부제/본문을 로그에 남기는 코드가 전혀 없다는 점이
 * 그 보장의 근거다. 로그에는 deviceId/appCode/status만 남긴다).
 */
@Service
@Transactional(readOnly = true)
public class CaptureIngestService {

    private static final Logger log = LoggerFactory.getLogger(CaptureIngestService.class);

    private static final int MAX_BODY_BYTES = 8 * 1024; // 8KB(§1.3)
    private static final Duration DEDUP_WINDOW = Duration.ofSeconds(60); // §1.6
    private static final List<String> OTP_KEYWORDS = List.of("인증번호", "OTP", "인증코드", "비밀번호");

    private final CaptureNotificationRepository notificationRepository;
    private final ObjectMapper objectMapper;

    public CaptureIngestService(CaptureNotificationRepository notificationRepository, ObjectMapper objectMapper) {
        this.notificationRepository = notificationRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public CaptureIngestAckResponse ingest(CaptureDeviceIdentity identity, @Nullable String appParam,
                                           @Nullable String contentType, String rawBody) {
        if (rawBody.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
            throw new BusinessException(ErrorCode.PAYLOAD_TOO_LARGE, "알림 본문이 8KB를 넘습니다.", "PAYLOAD_TOO_LARGE");
        }

        CaptureNotificationPayload parsed = parse(contentType, rawBody);
        String title = normalize(parsed.title());
        String subtitle = normalize(parsed.subtitle());
        String body = normalize(parsed.body());

        if (isBlank(title) && isBlank(body)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "제목과 본문이 모두 비어 있습니다.");
        }

        // §1.3 마지막 항목 — 인증번호 알림은 여기서 즉시 반환한다. 아래의 저장·로그 코드를 전혀 타지 않는다.
        if (containsOtpKeyword(title) || containsOtpKeyword(subtitle) || containsOtpKeyword(body)) {
            return new CaptureIngestAckResponse(null);
        }

        AppCodeResolution app = resolveAppCode(appParam);
        String contentHash = sha256Hex(String.join(" ", nullToEmpty(title), nullToEmpty(subtitle), nullToEmpty(body)));
        Instant now = Instant.now();
        boolean duplicate = notificationRepository
                .existsByFamilyIdAndDeviceIdAndAppCodeAndContentHashAndReceivedAtGreaterThanEqual(
                        identity.familyId(), identity.deviceId(), app.code(), contentHash, now.minus(DEDUP_WINDOW));

        CaptureNotification saved = notificationRepository.save(new CaptureNotification(
                identity.familyId(), identity.deviceId(), app.code(), app.raw(),
                title, subtitle, body, contentHash, now,
                duplicate ? CaptureStatus.DUPLICATE : CaptureStatus.RECEIVED, null));

        log.info("[capture] 알림 수신 device={} app={} status={}", identity.deviceId(), app.code(), saved.getStatus());
        return new CaptureIngestAckResponse(saved.getId());
    }

    /** JSON이면 {title,subtitle,body} 파싱, 그 외(일반 텍스트)는 첫 줄=title, 나머지=body(subtitle 없음, 원안 §3.1). */
    private CaptureNotificationPayload parse(@Nullable String contentType, String rawBody) {
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("json")) {
            try {
                return objectMapper.readValue(rawBody, CaptureNotificationPayload.class);
            } catch (RuntimeException e) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "요청 본문을 해석할 수 없습니다.");
            }
        }
        int idx = rawBody.indexOf('\n');
        if (idx < 0) {
            return new CaptureNotificationPayload(stripTrailingCr(rawBody), null, null);
        }
        String titleLine = stripTrailingCr(rawBody.substring(0, idx));
        String rest = rawBody.substring(idx + 1); // 본문 앞쪽 공백을 트림하지 않는다(원안 §3.1 주의사항)
        return new CaptureNotificationPayload(titleLine, null, rest);
    }

    private String stripTrailingCr(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    private @Nullable String normalize(@Nullable String value) {
        return value == null ? null : Normalizer.normalize(value, Normalizer.Form.NFC);
    }

    private boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    private boolean containsOtpKeyword(@Nullable String value) {
        if (value == null) {
            return false;
        }
        for (String keyword : OTP_KEYWORDS) {
            if (value.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String nullToEmpty(@Nullable String value) {
        return value == null ? "" : value;
    }

    /** 화이트리스트 매칭이면 raw=null(중복 보존 불필요), 아니면 UNKNOWN + 원래 값 보존(§1.3). */
    private AppCodeResolution resolveAppCode(@Nullable String appParam) {
        String trimmed = appParam == null ? null : appParam.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            return new AppCodeResolution(CaptureAppCode.UNKNOWN, null);
        }
        try {
            return new AppCodeResolution(CaptureAppCode.valueOf(trimmed), null);
        } catch (IllegalArgumentException e) {
            return new AppCodeResolution(CaptureAppCode.UNKNOWN, trimmed);
        }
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

    private record AppCodeResolution(CaptureAppCode code, @Nullable String raw) {
    }
}
