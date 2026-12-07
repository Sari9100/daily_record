package com.familyos.integration.telegram.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * architecture/23 §3.1·§7.2: 에이전트 토큰이 추가돼도 서비스 토큰 검증은 여전히 먼저·필수로 적용된다
 * (대체되지 않음 — X-Agent-Token 이 유효해도 X-Service-Token 이 없거나 틀리면 401).
 */
@ExtendWith(MockitoExtension.class)
class HermesServiceTokenFilterTest {

    private static final String PATH = "/api/v1/integrations/telegram/schedules";

    @Mock FilterChain chain;

    @Test
    void 서비스_토큰이_없으면_401이고_체인을_호출하지_않는다() throws Exception {
        HermesServiceTokenFilter filter = new HermesServiceTokenFilter("expected-secret", new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void 서비스_토큰_미설정이면_fail_closed로_항상_401() throws Exception {
        HermesServiceTokenFilter filter = new HermesServiceTokenFilter(null, new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.addHeader("X-Service-Token", "anything");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void 올바른_서비스_토큰이면_체인을_통과한다() throws Exception {
        HermesServiceTokenFilter filter = new HermesServiceTokenFilter("expected-secret", new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.addHeader("X-Service-Token", "expected-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }
}
