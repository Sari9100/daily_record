package com.familyos.integration.telegram.security;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.common.context.AuthUser;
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
import java.util.Optional;

/**
 * {@code X-Agent-Token} 신원 결정(architecture/23 §3.1). {@code /api/v1/integrations/telegram/**} 에만
 * 관여하며, {@link HermesServiceTokenFilter} 다음(서비스 토큰은 그대로 먼저 적용 — 이 필터는 그걸
 * 대체하지 않고 추가된다)에 배치한다.
 *
 * <p>헤더가 없으면 통과(기존 telegramUserId 경로 — {@link TelegramActorResolver} 가 처리).
 * 헤더가 있는데 무효하면 401. 유효하면 {@link AuthUser} 를 요청 속성({@link #RESOLVED_USER_ATTR})에
 * 담아 통과시킨다 — {@code TelegramActorResolver} 가 이 속성을 최우선으로 읽는다.
 *
 * <p>토큰 값 자체는 어떤 경우에도 로그에 남기지 않는다(비교 실패 포함).
 */
public class AgentTokenFilter extends OncePerRequestFilter {

    static final String RESOLVED_USER_ATTR = "com.familyos.assistant.AGENT_RESOLVED_USER";

    private static final String PATH_PREFIX = "/api/v1/integrations/telegram/";
    private static final String HEADER = "X-Agent-Token";

    private final AgentIdentityResolver resolver;
    private final ObjectMapper objectMapper;

    public AgentTokenFilter(AgentIdentityResolver resolver, ObjectMapper objectMapper) {
        this.resolver = resolver;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith(PATH_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = request.getHeader(HEADER);
        if (token == null || token.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }
        Optional<AuthUser> resolved = resolver.resolveByToken(token);
        if (resolved.isEmpty()) {
            writeUnauthorized(response);
            return;
        }
        request.setAttribute(RESOLVED_USER_ATTR, resolved.get());
        filterChain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(ErrorCode.UNAUTHENTICATED.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(
                response.getWriter(),
                ApiResponse.error(ErrorCode.UNAUTHENTICATED, "유효한 에이전트 토큰이 필요합니다."));
    }
}
