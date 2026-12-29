package com.familyos.capture.security;

import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.common.web.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentMap;

/**
 * {@code X-Capture-Device-Token} 신원 결정(architecture/53 §1.4, D1·D7). {@code AgentTokenFilter}와
 * 같은 패턴 — {@code /api/v1/ingest/notifications}에만 관여하고, 다른 경로는 그대로 통과시킨다.
 *
 * <p>OncePerRequestFilter는 Spring MVC 디스패치 이전에 동작해 {@code @ExceptionHandler}를 타지
 * 않으므로(D7), 401(헤더 없음/무효/폐기)과 429(레이트리밋)는 이 필터 안에서 직접 JSON을 써서
 * 응답한다 — {@link CaptureDeviceIdentityResolver}가 던지는 {@link BusinessException}을 여기서
 * 잡는다. 400/413(본문 형식·크기)은 이 필터의 관심사가 아니다 — 컨트롤러/서비스가
 * {@link BusinessException}으로 던져 {@code GlobalExceptionHandler}를 타게 둔다(토큰 검증 이후
 * 단계라 필터를 통과한 뒤의 일이므로).
 *
 * <p>레이트리밋(§1.5)은 이 필터 인스턴스가 들고 있는 {@link ConcurrentHashMap}에 기기별 슬라이딩
 * 윈도우(60초, 분당 60건)를 직접 구현한다(D3 — 새 의존성 추가하지 않음). 이 필터는
 * {@code SecurityConfig.filterChain()} 빈 메서드 안에서 1회만 생성돼 모든 요청에 재사용되므로
 * (Spring Security 필터는 싱글턴) 맵이 요청 간에 유지된다.
 */
public class CaptureDeviceTokenFilter extends OncePerRequestFilter {

    public static final String RESOLVED_IDENTITY_ATTR = "com.familyos.capture.CAPTURE_RESOLVED_IDENTITY";

    static final String PATH = "/api/v1/ingest/notifications";
    static final String HEADER = "X-Capture-Device-Token";

    private static final int RATE_LIMIT_PER_WINDOW = 60;
    private static final Duration RATE_LIMIT_WINDOW = Duration.ofSeconds(60);

    private final CaptureDeviceIdentityResolver resolver;
    private final ObjectMapper objectMapper;
    private final ConcurrentMap<Long, ConcurrentLinkedDeque<Instant>> hitsByDevice = new ConcurrentHashMap<>();

    public CaptureDeviceTokenFilter(CaptureDeviceIdentityResolver resolver, ObjectMapper objectMapper) {
        this.resolver = resolver;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith(PATH)) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = request.getHeader(HEADER);
        if (token == null || token.isBlank()) {
            writeError(response, ErrorCode.UNAUTHENTICATED, "기기 토큰이 필요합니다.", "TOKEN_MISSING");
            return;
        }
        CaptureDeviceIdentity identity;
        try {
            identity = resolver.resolve(token);
        } catch (BusinessException e) {
            writeError(response, e.getErrorCode(), e.getMessage(), e.getReason());
            return;
        }
        if (isRateLimited(identity.deviceId())) {
            writeError(response, ErrorCode.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도하세요.", "RATE_LIMITED");
            return;
        }
        request.setAttribute(RESOLVED_IDENTITY_ATTR, identity);
        filterChain.doFilter(request, response);
    }

    /** 분당(60초 슬라이딩 윈도우) 60건 초과 시 true. 통과한 요청은 기록에 추가된다. */
    private boolean isRateLimited(Long deviceId) {
        ConcurrentLinkedDeque<Instant> hits = hitsByDevice.computeIfAbsent(deviceId, k -> new ConcurrentLinkedDeque<>());
        Instant now = Instant.now();
        Instant cutoff = now.minus(RATE_LIMIT_WINDOW);
        synchronized (hits) {
            while (!hits.isEmpty() && hits.peekFirst().isBefore(cutoff)) {
                hits.pollFirst();
            }
            if (hits.size() >= RATE_LIMIT_PER_WINDOW) {
                return true;
            }
            hits.addLast(now);
            return false;
        }
    }

    private void writeError(HttpServletResponse response, ErrorCode code, String message, String reason)
            throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(code, message, Map.of("reason", reason)));
    }
}
