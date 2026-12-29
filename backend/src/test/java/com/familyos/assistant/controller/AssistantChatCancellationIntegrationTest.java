package com.familyos.assistant.controller;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.assistant.config.AssistantProperties;
import com.familyos.assistant.entity.AssistantConversation;
import com.familyos.assistant.entity.AssistantMessage;
import com.familyos.assistant.repository.AssistantConversationRepository;
import com.familyos.assistant.repository.AssistantMessageRepository;
import com.familyos.assistant.service.AssistantService;
import com.familyos.assistant.service.HermesChatClient;
import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.security.JwtProvider;
import com.familyos.common.security.RestAccessDeniedHandler;
import com.familyos.common.security.RestAuthenticationEntryPoint;
import com.familyos.common.security.SecurityConfig;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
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
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-4 §3.3 M1 / §9-3: 가짜 Hermes 가 delta 없이 오래 머무는 중에 연결이 끊기면(앱 쪽 async context
 * complete) 곧바로 취소되고 사람별 동시-1건 잠금(busyPersons)이 풀리는지 — 그래서 바로 이어지는 두
 * 번째 {@code /chat} 이 409(ASSISTANT_BUSY)가 아닌지 확인한다.
 *
 * <p>{@link AssistantControllerAsyncDispatchTest} 와 같은 이유로 {@code AssistantService} 를 mock 하지
 * 않고 — M1은 {@code AssistantService.runChat} 의 {@code onGone} 배선과 {@link HermesChatClient} 의
 * 취소 핸들이 실제로 맞물려야 드러나는 동작이라, 둘 다 <b>실제 빈</b>을 쓴다(저장소·식별자 해석만 mock).
 * 응답 스트림 완료는 {@code emitter.complete()} 가 아니라(핸들러가 아직 없으면 무효) MockMvc 가 반환한
 * 실제 {@code MockHttpServletRequest} 의 {@code AsyncContext.complete()} 로 일으킨다 — 그래야
 * {@code SseEmitter.initialize(handler)} 로 등록된 진짜 완료 콜백(= {@code onGone})이 호출된다.
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = AssistantChatCancellationIntegrationTest.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.access-secret=test-access-secret-please-change-32-bytes-minimum",
        "jwt.refresh-secret=test-refresh-secret-please-change-32-bytes-minimum",
        "jwt.access-ttl=PT30M",
        "jwt.refresh-ttl=P14D",
        "app.cors.allowed-origins=http://localhost:8081",
        "hermes.service-token=",
        // hermesTimeout을 넉넉히 둔다 — 취소가 안 되면 두 번째 chat()이 그 시간만큼 409로 막혀야
        // 테스트가 "안 된 경우"와 "된 경우"를 확실히 구분한다. SecurityConfig가 이미
        // @EnableConfigurationProperties(AssistantProperties.class)로 이 빈을 등록하므로(아래 TestConfig에서
        // 따로 @Bean을 만들면 중복 등록이 된다), 값은 여기 프로퍼티로만 준다.
        "familyos.assistant.hermes-timeout=PT20S",
        "familyos.assistant.heartbeat-interval=PT30S",
})
class AssistantChatCancellationIntegrationTest {

    private static final Long PERSON_ID = 1L;
    private static final Long FAMILY_ID = 1L;

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @org.springframework.context.annotation.Import({
            SecurityConfig.class, JwtProvider.class, RestAuthenticationEntryPoint.class,
            RestAccessDeniedHandler.class, AssistantController.class, AssistantService.class, HermesChatClient.class,
    })
    static class TestConfig implements WebMvcConfigurer {

        @Override
        public void configureMessageConverters(List<HttpMessageConverter<?>> converters) {
            converters.add(new JacksonJsonHttpMessageConverter());
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        AssistantConversationRepository conversationRepository() {
            return mock(AssistantConversationRepository.class);
        }

        @Bean
        AssistantMessageRepository messageRepository() {
            return mock(AssistantMessageRepository.class);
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
    @Autowired AssistantConversationRepository conversationRepository;
    @Autowired AgentIdentityResolver agentIdentityResolver;

    MockMvc mockMvc;
    HttpServer fakeHermes;
    final CountDownLatch fakeHermesEntered = new CountDownLatch(1);

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();

        fakeHermes = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fakeHermes.createContext("/v1/chat/completions", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            fakeHermesEntered.countDown();
            try {
                Thread.sleep(30_000); // 델타 없이 오래 머무는 가짜 Hermes(M1 재현)
            } catch (InterruptedException ignored) {
                // 클라이언트가 취소(스트림 close)하면 여기서 끊길 수 있음 — 무시.
            }
        });
        fakeHermes.start();
        String baseUrl = "http://127.0.0.1:" + fakeHermes.getAddress().getPort();

        AssistantProperties.Agent agent = new AssistantProperties.Agent(PERSON_ID, baseUrl, "api-key", "mcp-token");
        lenient().when(agentIdentityResolver.agentFor(PERSON_ID)).thenReturn(Optional.of(agent));
        lenient().when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(eq(FAMILY_ID), eq(PERSON_ID)))
                .thenReturn(Optional.empty());
        lenient().when(conversationRepository.save(any(AssistantConversation.class))).thenAnswer(inv -> {
            AssistantConversation c = inv.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(c, "id", 900L);
            return c;
        });
    }

    @AfterEach
    void tearDown() {
        fakeHermes.stop(0);
    }

    private String accessToken() {
        AuthUser user = new AuthUser(PERSON_ID, 1L, FAMILY_ID, FamilyRole.PARENT);
        return jwtProvider.createAccessToken(user);
    }

    @Test
    void 연결이_끊기면_즉시_취소되고_잠금이_곧바로_풀린다() throws Exception {
        String token = accessToken();

        MvcResult first = mockMvc.perform(post("/api/v1/me/assistant/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"안녕\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        // 백그라운드 워커가 실제로 가짜 Hermes 에 연결했는지 확인(그때까지 busyPersons 에 잠겨 있다).
        assertThat(fakeHermesEntered.await(3, TimeUnit.SECONDS)).isTrue();

        // "앱 끊김" — 핸들러가 실제로 등록된 뒤라(MockMvc 가 initialize() 를 거쳤다) AsyncContext.complete()
        // 가 진짜 onCompletion(=onGone) 콜백을 깨운다(emitter.complete() 직접 호출과 달리 handler 가
        // null 이 아니다).
        first.getRequest().getAsyncContext().complete();

        // 곧바로 두 번째 chat() 을 보낸다 — 잠금이 안 풀렸다면 409(ASSISTANT_BUSY), 풀렸다면 다시
        // asyncStarted(새 백그라운드 요청이 시작됨. 두 번째 요청도 같은 가짜 Hermes 로 간다).
        boolean released = false;
        BusyOrStarted last = null;
        for (int i = 0; i < 20 && !released; i++) {
            Thread.sleep(100);
            last = tryChatOnce(token);
            released = last == BusyOrStarted.STARTED;
        }
        assertThat(released)
                .withFailMessage("두 번째 chat()이 끝까지 409(ASSISTANT_BUSY)였다 — 잠금이 안 풀렸다. 마지막 결과=%s", last)
                .isTrue();
    }

    private enum BusyOrStarted { BUSY, STARTED }

    private BusyOrStarted tryChatOnce(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/me/assistant/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"또\"}"))
                .andReturn();
        if (result.getResponse().getStatus() == 409) {
            return BusyOrStarted.BUSY;
        }
        assertThat(result.getRequest().isAsyncStarted()).isTrue();
        result.getRequest().getAsyncContext().complete(); // 뒷정리 — 다음 반복이 또 걸리지 않게.
        return BusyOrStarted.STARTED;
    }
}
