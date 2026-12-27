package com.familyos.capture.security;

import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * architecture/53 §1.4·§1.5, D1·D7: 기기 토큰 필터 — 있고 유효하면 요청 속성에 신원을 남기고 통과,
 * 없거나 무효/폐기면 401(체인 미호출), 분당 60건을 넘기면 429.
 */
@ExtendWith(MockitoExtension.class)
class CaptureDeviceTokenFilterTest {

    private static final CaptureDeviceIdentity IDENTITY = new CaptureDeviceIdentity(10L, 1L, 5L);

    @Mock CaptureDeviceIdentityResolver resolver;
    @Mock FilterChain chain;

    CaptureDeviceTokenFilter filter;

    @BeforeEach
    void setUp() {
        filter = new CaptureDeviceTokenFilter(resolver, new ObjectMapper());
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ingest/notifications");
        request.addHeader("X-Capture-Device-Token", "valid-token");
        return request;
    }

    @Test
    void 유효한_토큰은_요청_속성에_신원을_남기고_체인을_통과시킨다() throws Exception {
        when(resolver.resolve("valid-token")).thenReturn(IDENTITY);
        MockHttpServletRequest request = request();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(request.getAttribute(CaptureDeviceTokenFilter.RESOLVED_IDENTITY_ATTR)).isSameAs(IDENTITY);
        verify(chain).doFilter(request, response);
    }

    @Test
    void 헤더가_없으면_401_체인_미호출() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ingest/notifications");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(chain, never()).doFilter(any(), any());
        verify(resolver, never()).resolve(any());
    }

    @Test
    void 리졸버가_던진_BusinessException을_그대로_401로_응답한다() throws Exception {
        when(resolver.resolve("forged")).thenThrow(
                new BusinessException(ErrorCode.UNAUTHENTICATED, "폐기된 기기 토큰입니다.", "TOKEN_REVOKED"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ingest/notifications");
        request.addHeader("X-Capture-Device-Token", "forged");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("TOKEN_REVOKED");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void 분당_60건을_넘기면_429이고_61번째_요청은_체인을_타지_않는다() throws Exception {
        when(resolver.resolve("valid-token")).thenReturn(IDENTITY);

        for (int i = 0; i < 60; i++) {
            filter.doFilter(request(), new MockHttpServletResponse(), chain);
        }
        verify(chain, times(60)).doFilter(any(), any());

        MockHttpServletRequest request61 = request();
        MockHttpServletResponse response61 = new MockHttpServletResponse();
        filter.doFilter(request61, response61, chain);

        assertThat(response61.getStatus()).isEqualTo(429);
        assertThat(response61.getContentAsString()).contains("RATE_LIMITED");
        verify(chain, times(60)).doFilter(any(), any()); // 여전히 60 — 61번째는 체인을 안 탐
    }

    @Test
    void 캡처_경로가_아니면_관여하지_않는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/me/assistant/status");
        request.addHeader("X-Capture-Device-Token", "whatever");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(resolver, never()).resolve(any());
    }
}
