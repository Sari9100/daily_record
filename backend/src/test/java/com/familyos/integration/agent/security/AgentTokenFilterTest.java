package com.familyos.integration.telegram.security;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * architecture/23 §3.1: X-Agent-Token 필터 — 있고 유효하면 요청 속성에 신원을 남기고 통과,
 * 있는데 무효하면 401(체인 미호출), 없으면 그대로 통과(기존 telegramUserId 경로 유지).
 */
@ExtendWith(MockitoExtension.class)
class AgentTokenFilterTest {

    private static final AuthUser RESOLVED = new AuthUser(5L, null, 1L, FamilyRole.PARENT);

    @Mock AgentIdentityResolver resolver;
    @Mock FilterChain chain;

    AgentTokenFilter filter;

    @BeforeEach
    void setUp() {
        filter = new AgentTokenFilter(resolver, new ObjectMapper());
    }

    @Test
    void 유효한_토큰은_요청_속성에_신원을_남기고_체인을_통과시킨다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/integrations/telegram/schedules");
        request.addHeader("X-Agent-Token", "valid-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(resolver.resolveByToken("valid-token")).thenReturn(Optional.of(RESOLVED));

        filter.doFilter(request, response, chain);

        assertThat(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).isSameAs(RESOLVED);
        verify(chain).doFilter(request, response);
    }

    @Test
    void 무효한_토큰은_401이고_체인을_호출하지_않는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/integrations/telegram/schedules");
        request.addHeader("X-Agent-Token", "forged-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(resolver.resolveByToken("forged-token")).thenReturn(Optional.empty());

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).isNull();
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void 헤더가_없으면_그대로_통과한다_telegramUserId_경로_유지() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/integrations/telegram/schedules");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).isNull();
        verify(chain).doFilter(request, response);
    }

    @Test
    void 텔레그램_경로가_아니면_관여하지_않는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/me/assistant/status");
        request.addHeader("X-Agent-Token", "whatever");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(resolver, never()).resolveByToken(org.mockito.ArgumentMatchers.anyString());
    }
}
