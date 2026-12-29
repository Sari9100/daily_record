package com.familyos.capture.controller;

import com.familyos.capture.dto.CaptureIngestAckResponse;
import com.familyos.capture.security.CaptureDeviceIdentity;
import com.familyos.capture.security.CaptureDeviceIdentityResolver;
import com.familyos.capture.service.CaptureIngestService;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.common.security.JwtProvider;
import com.familyos.common.security.RestAccessDeniedHandler;
import com.familyos.common.security.RestAuthenticationEntryPoint;
import com.familyos.common.security.SecurityConfig;
import com.familyos.common.web.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * architecture/53 §4-2·§7-2~4 — 실제 {@link SecurityConfig} 필터 체인(AgentApiAuthFilterChainTest와
 * 같은 "DB 없는 최소 WebApplicationContext" 방식)으로 /api/v1/ingest/notifications 를 검증한다.
 *
 * <p>D4 확인: {@link ErrorCode#PAYLOAD_TOO_LARGE}는 {@link GlobalExceptionHandler} 수정 없이도
 * 서비스가 던진 {@link BusinessException}만으로 413이 응답됨을 증명한다(핸들러가 제너릭하게
 * {@code e.getErrorCode().status()}를 쓰기 때문). D7 확인: 401(토큰 없음/무효)과 429(레이트리밋)는
 * {@link com.familyos.capture.security.CaptureDeviceTokenFilter}가 디스패치 이전에 직접 응답한다.
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = CaptureIngestAuthFilterChainTest.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.access-secret=test-access-secret-please-change-32-bytes-minimum",
        "jwt.refresh-secret=test-refresh-secret-please-change-32-bytes-minimum",
        "jwt.access-ttl=PT30M",
        "jwt.refresh-ttl=P14D",
        "app.cors.allowed-origins=http://localhost:8081",
        "hermes.service-token=unused-in-this-test",
})
class CaptureIngestAuthFilterChainTest {

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @org.springframework.context.annotation.Import({
            SecurityConfig.class, JwtProvider.class, RestAuthenticationEntryPoint.class,
            RestAccessDeniedHandler.class, CaptureIngestController.class, GlobalExceptionHandler.class,
    })
    static class TestConfig implements WebMvcConfigurer {

        @Override
        public void configureMessageConverters(List<HttpMessageConverter<?>> converters) {
            // 컨트롤러가 @RequestBody String(JSON/text-plain 원문을 그대로, 파싱은 서비스 계층이 함)을
            // 받으므로 문자열 컨버터를 JSON에도 먼저 매치시킨다 — 운영 앱은 Boot 자동구성이 기본 세트를
            // 깔아주지만 이 최소 컨텍스트는 직접 등록해야 하고, Jackson 컨버터가 먼저면 본문을 JSON
            // 객체로 파싱하려다 실패한다(우리는 그 원문 그대로를 String으로 받고 싶다).
            // 기본 생성자는 ISO-8859-1을 쓴다 — 운영 앱은 Boot 자동구성이 UTF-8로 등록하므로 그대로 맞춘다
            // (안 맞추면 한글 등 비ASCII 본문이 이 테스트에서만 깨져 보인다, 운영 동작과는 무관).
            org.springframework.http.converter.StringHttpMessageConverter stringConverter =
                    new org.springframework.http.converter.StringHttpMessageConverter(StandardCharsets.UTF_8);
            stringConverter.setSupportedMediaTypes(List.of(MediaType.TEXT_PLAIN, MediaType.APPLICATION_JSON));
            converters.add(stringConverter);
            converters.add(new JacksonJsonHttpMessageConverter());
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        CaptureIngestService captureIngestService() {
            return mock(CaptureIngestService.class);
        }

        @Bean
        CaptureDeviceIdentityResolver captureDeviceIdentityResolver() {
            return mock(CaptureDeviceIdentityResolver.class);
        }

        // AgentTokenFilter(/integrations/agent/** 전용)도 체인에 함께 있지만 이 테스트 경로와
        // 겹치지 않는다 — AgentIdentityResolver는 호출되지 않으므로 mock만 채워 컨텍스트가 뜨게 한다.
        @Bean
        com.familyos.assistant.AgentIdentityResolver agentIdentityResolver() {
            return mock(com.familyos.assistant.AgentIdentityResolver.class);
        }
    }

    @Autowired WebApplicationContext wac;
    @Autowired CaptureDeviceIdentityResolver captureDeviceIdentityResolver;
    @Autowired CaptureIngestService captureIngestService;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();
    }

    @Test
    void 기기_토큰_헤더가_없으면_401() throws Exception {
        mockMvc.perform(post("/api/v1/ingest/notifications")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("제목\n본문"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 기기_토큰이_무효하면_401_TOKEN_INVALID() throws Exception {
        when(captureDeviceIdentityResolver.resolve("forged")).thenThrow(
                new BusinessException(ErrorCode.UNAUTHENTICATED, "유효한 기기 토큰이 아닙니다.", "TOKEN_INVALID"));

        mockMvc.perform(post("/api/v1/ingest/notifications")
                        .header("X-Capture-Device-Token", "forged")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("제목\n본문"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("TOKEN_INVALID")));
    }

    @Test
    void 유효한_기기_토큰이면_202로_접수된다() throws Exception {
        // 레이트리밋 버킷은 deviceId별이라, 다른 테스트와 겹치지 않게 테스트마다 별개의 deviceId/토큰을 쓴다
        // (CaptureDeviceTokenFilter 인스턴스는 캐시된 Spring 컨텍스트 생존 기간 내내 재사용되므로 공유 토큰을
        // 쓰면 테스트 실행 순서에 따라 레이트리밋 카운트가 다른 테스트로 샌다).
        CaptureDeviceIdentity identity = new CaptureDeviceIdentity(202L, 1L, 5L);
        when(captureDeviceIdentityResolver.resolve("token-202")).thenReturn(identity);
        when(captureIngestService.ingest(identity, "KAKAOBANK", MediaType.TEXT_PLAIN_VALUE, "제목\n본문"))
                .thenReturn(new CaptureIngestAckResponse(99L));

        mockMvc.perform(post("/api/v1/ingest/notifications?app=KAKAOBANK")
                        .header("X-Capture-Device-Token", "token-202")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("제목\n본문"))
                .andExpect(status().isAccepted())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("99")));
    }

    /** D4 — GlobalExceptionHandler를 고치지 않고도 새 ErrorCode(413)가 올바른 상태코드로 응답되는지. */
    @Test
    void 서비스가_PAYLOAD_TOO_LARGE를_던지면_413으로_응답된다() throws Exception {
        CaptureDeviceIdentity identity = new CaptureDeviceIdentity(413L, 1L, 5L);
        when(captureDeviceIdentityResolver.resolve("token-413")).thenReturn(identity);
        when(captureIngestService.ingest(identity, null, MediaType.TEXT_PLAIN_VALUE, "big"))
                .thenThrow(new BusinessException(ErrorCode.PAYLOAD_TOO_LARGE, "알림 본문이 8KB를 넘습니다.", "PAYLOAD_TOO_LARGE"));

        mockMvc.perform(post("/api/v1/ingest/notifications")
                        .header("X-Capture-Device-Token", "token-413")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("big"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("PAYLOAD_TOO_LARGE")));
    }

    /** D1·D7 — 다른 보호 경로(JWT)는 이 필터의 영향을 받지 않는다(회귀 없음). */
    @Test
    void 다른_경로는_기기_토큰_필터의_영향을_받지_않는다() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized()); // JWT 미제공 — 기기 토큰 필터가 아니라 JwtAuthenticationFilter/EntryPoint 가 처리
    }

    @Test
    void 분당_60건을_넘기면_429() throws Exception {
        CaptureDeviceIdentity identity = new CaptureDeviceIdentity(429L, 1L, 5L);
        when(captureDeviceIdentityResolver.resolve("token-429")).thenReturn(identity);
        when(captureIngestService.ingest(identity, null, MediaType.TEXT_PLAIN_VALUE, "제목\n본문"))
                .thenReturn(new CaptureIngestAckResponse(1L));

        for (int i = 0; i < 60; i++) {
            mockMvc.perform(post("/api/v1/ingest/notifications")
                            .header("X-Capture-Device-Token", "token-429")
                            .contentType(MediaType.TEXT_PLAIN)
                            .content("제목\n본문"))
                    .andExpect(status().isAccepted());
        }

        mockMvc.perform(post("/api/v1/ingest/notifications")
                        .header("X-Capture-Device-Token", "token-429")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("제목\n본문"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("RATE_LIMITED")));
    }
}
