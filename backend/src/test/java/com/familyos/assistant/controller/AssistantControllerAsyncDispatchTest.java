package com.familyos.assistant.controller;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.assistant.service.AssistantService;
import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.security.JwtProvider;
import com.familyos.common.security.RestAccessDeniedHandler;
import com.familyos.common.security.RestAuthenticationEntryPoint;
import com.familyos.common.security.SecurityConfig;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * problems/20 §8 B2: {@code SseEmitter.complete()} 가 일으키는 ASYNC 재디스패치가
 * {@code AuthorizationFilter} 에서 거부되지 않는지 확인한다(수정 전: {@code JwtAuthenticationFilter}
 * 가 ASYNC 디스패치를 건너뛰어 인증이 비어 있는 채로 {@code anyRequest().authenticated()}에 걸려
 * {@code AuthorizationDeniedException} 이 났다 — 응답이 이미 커밋된 뒤라 사용자 화면에서는
 * "Load failed"로 보였다). {@link SecurityConfig} 의 {@code dispatcherTypeMatchers(ASYNC,
 * ERROR).permitAll()} 가 실제로 그 재디스패치를 통과시키는지, MockMvc 의 {@code asyncDispatch}로
 * 재디스패치 자체를 실행해 검증한다.
 *
 * <p>이 프로젝트의 Spring Boot 버전(4.1)에는 {@code spring-boot-test-autoconfigure}의 웹 슬라이스
 * 모듈(예: {@code @WebMvcTest})이 의존성에 없다(build.gradle 은 이 작업의 허용 파일이 아니다). 대신
 * 순수 {@code spring-security-config}+{@code spring-test}만으로 최소 {@code WebApplicationContext}
 * 를 직접 구성한다 — DB/JPA/Flyway 자동구성은 전혀 거치지 않는다(새 의존성·DB 불필요).
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = AssistantControllerAsyncDispatchTest.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.access-secret=test-access-secret-please-change-32-bytes-minimum",
        "jwt.refresh-secret=test-refresh-secret-please-change-32-bytes-minimum",
        "jwt.access-ttl=PT30M",
        "jwt.refresh-ttl=P14D",
        "app.cors.allowed-origins=http://localhost:8081",
        "hermes.service-token=",
})
class AssistantControllerAsyncDispatchTest {

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @org.springframework.context.annotation.Import({
            SecurityConfig.class, JwtProvider.class, RestAuthenticationEntryPoint.class,
            RestAccessDeniedHandler.class, AssistantController.class,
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
        AssistantService assistantService() {
            return mock(AssistantService.class);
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
    @Autowired JwtProvider jwtProvider;
    @Autowired AssistantService assistantService;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();
    }

    @Test
    void SSE_완료후_ASYNC_재디스패치가_거부되지_않고_2xx로_끝난다() throws Exception {
        AuthUser user = new AuthUser(1L, 2L, 1L, FamilyRole.PARENT);
        String accessToken = jwtProvider.createAccessToken(user);

        SseEmitter emitter = new SseEmitter(0L);
        when(assistantService.chat(eq("안녕"))).thenReturn(emitter);

        MvcResult result = mockMvc.perform(post("/api/v1/me/assistant/chat")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"안녕\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        // AssistantService.chat()은 mock이라 백그라운드 스레드가 없다 — emitter.complete()를
        // 직접 호출해 실제 서비스가 정상 응답을 끝낼 때와 같은 ASYNC 재디스패치를 일으킨다.
        emitter.send(SseEmitter.event().name("done").data(Map.of("messageId", 1)));
        emitter.complete();

        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().is2xxSuccessful());
    }
}
