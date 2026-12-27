package com.familyos.integration.agent.controller;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.security.JwtProvider;
import com.familyos.common.security.RestAccessDeniedHandler;
import com.familyos.common.security.RestAuthenticationEntryPoint;
import com.familyos.common.security.SecurityConfig;
import com.familyos.integration.agent.dto.AgentLedgerLookupResponse;
import com.familyos.integration.agent.service.AgentApiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-4 §9-1 "실제 필터 체인 테스트": {@code /integrations/agent/**} 의 실제 {@link SecurityConfig}
 * 필터 체인(서비스 토큰 → 에이전트 토큰)을 {@link AssistantControllerAsyncDispatchTest} 방식(순수
 * spring-security-config+spring-test 최소 WebApplicationContext, DB/JPA 없음)으로 검증한다.
 *
 * <p>서비스 토큰({@code X-Service-Token})이 항상 먼저 걸리고, 그 다음에야 에이전트
 * 토큰({@code X-Agent-Token})이 신원을 정한다 — 이 경로는 둘 다 필수다(C-4 §3.1, 옛 telegramUserId
 * 폴백 없음).
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = AgentApiAuthFilterChainTest.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.access-secret=test-access-secret-please-change-32-bytes-minimum",
        "jwt.refresh-secret=test-refresh-secret-please-change-32-bytes-minimum",
        "jwt.access-ttl=PT30M",
        "jwt.refresh-ttl=P14D",
        "app.cors.allowed-origins=http://localhost:8081",
        "hermes.service-token=expected-service-token",
})
class AgentApiAuthFilterChainTest {

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @org.springframework.context.annotation.Import({
            SecurityConfig.class, JwtProvider.class, RestAuthenticationEntryPoint.class,
            RestAccessDeniedHandler.class, AgentApiController.class,
    })
    static class TestConfig implements WebMvcConfigurer {

        @Override
        public void configureMessageConverters(List<HttpMessageConverter<?>> converters) {
            // Boot 의 Jackson3(tools.jackson) 자동구성을 거치지 않으므로 직접 등록한다.
            converters.add(new JacksonJsonHttpMessageConverter());
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        AgentApiService agentApiService() {
            return mock(AgentApiService.class);
        }

        @Bean
        AgentIdentityResolver agentIdentityResolver() {
            return mock(AgentIdentityResolver.class);
        }

        @Bean
        com.familyos.capture.security.CaptureDeviceIdentityResolver captureDeviceIdentityResolver() {
            return mock(com.familyos.capture.security.CaptureDeviceIdentityResolver.class);
        }
    }

    @Autowired WebApplicationContext wac;
    @Autowired AgentIdentityResolver agentIdentityResolver;
    @Autowired AgentApiService agentApiService;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();
    }

    @Test
    void 서비스_토큰이_없으면_401() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/agent/ledger-lookup"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 서비스_토큰이_틀리면_401() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/agent/ledger-lookup")
                        .header("X-Service-Token", "wrong-token")
                        .header("X-Agent-Token", "whatever"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 서비스_토큰은_맞아도_에이전트_토큰이_없으면_401() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/agent/ledger-lookup")
                        .header("X-Service-Token", "expected-service-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 서비스_토큰은_맞아도_에이전트_토큰이_무효하면_401() throws Exception {
        when(agentIdentityResolver.resolveByToken("forged")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/integrations/agent/ledger-lookup")
                        .header("X-Service-Token", "expected-service-token")
                        .header("X-Agent-Token", "forged"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 서비스_토큰과_에이전트_토큰_모두_유효하면_통과한다() throws Exception {
        AuthUser resolved = new AuthUser(1L, null, 1L, FamilyRole.PARENT);
        when(agentIdentityResolver.resolveByToken("valid-agent-token")).thenReturn(Optional.of(resolved));
        when(agentApiService.ledgerLookup()).thenReturn(new AgentLedgerLookupResponse(List.of(), List.of(), List.of()));

        mockMvc.perform(get("/api/v1/integrations/agent/ledger-lookup")
                        .header("X-Service-Token", "expected-service-token")
                        .header("X-Agent-Token", "valid-agent-token"))
                .andExpect(status().isOk());
    }
}
