package com.familyos.common.security;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.assistant.config.AssistantProperties;
import com.familyos.integration.google.GoogleProperties;
import com.familyos.integration.telegram.HermesProperties;
import com.familyos.integration.telegram.TelegramSenderProperties;
import com.familyos.integration.telegram.security.AgentTokenFilter;
import com.familyos.integration.telegram.security.HermesServiceTokenFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.ObjectMapper;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Spring Security 7 (Boot 4) 설정.
 *
 * <ul>
 *   <li>STATELESS — JWT 라 세션 미사용</li>
 *   <li>CSRF 비활성 — Authorization 헤더 방식(쿠키 미사용)이라 안전</li>
 *   <li>{@code authorizeHttpRequests} (Security 7) — permitAll 경로만 공개, 나머지 인증</li>
 *   <li>{@link JwtAuthenticationFilter} 를 인증 필터 앞에 배치</li>
 *   <li>401=EntryPoint / 403=AccessDeniedHandler 로 JSON 응답</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({JwtProperties.class, HermesProperties.class, GoogleProperties.class,
        TelegramSenderProperties.class, AssistantProperties.class})
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final HermesProperties hermesProperties;
    private final AgentIdentityResolver agentIdentityResolver;
    private final ObjectMapper objectMapper;
    private final List<String> allowedOrigins;

    public SecurityConfig(RestAuthenticationEntryPoint authenticationEntryPoint,
                          RestAccessDeniedHandler accessDeniedHandler,
                          HermesProperties hermesProperties,
                          AgentIdentityResolver agentIdentityResolver,
                          ObjectMapper objectMapper,
                          @org.springframework.beans.factory.annotation.Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
        this.hermesProperties = hermesProperties;
        this.agentIdentityResolver = agentIdentityResolver;
        this.objectMapper = objectMapper;
        this.allowedOrigins = allowedOrigins;
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtProvider jwtProvider) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // SSE(/me/assistant/chat) 의 emitter.complete()가 ASYNC 디스패치를 일으켜 같은
                        // 요청이 보안 필터 체인을 다시 탄다. JwtAuthenticationFilter(OncePerRequestFilter)
                        // 는 그 디스패치를 건너뛰므로 인증이 비어 있어 AuthorizationFilter 가 거부하고,
                        // 응답은 이미 커밋된 상태라 Tomcat이 비정상 종료한다(problems/20 §8 B2). 실제
                        // 접근 검사는 최초 REQUEST 디스패치에서 이미 끝났으므로 ASYNC/ERROR 재디스패치는
                        // 그대로 통과시킨다.
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ASYNC, jakarta.servlet.DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh"
                        ).permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        // 사진 raw 서빙: 서명(HMAC)+만료가 곧 권한(capability URL) → 헤더 인증 면제
                        .requestMatchers(HttpMethod.GET, "/api/v1/photos/*/raw").permitAll()
                        // Hermes 내부 API: JWT 면제 + HermesServiceTokenFilter 가 서비스 토큰 검증
                        .requestMatchers("/api/v1/integrations/telegram/**").permitAll()
                        // 구글 OAuth 콜백: 브라우저 리디렉션(JWT 없음) → state HMAC 로 주체 검증
                        .requestMatchers(HttpMethod.GET, "/api/v1/integrations/google/callback").permitAll()
                        // 구글 푸시 webhook(Phase 3): 구글 서버가 JWT 없이 POST → 채널토큰(X-Goog-Channel-Token) 으로 검증
                        .requestMatchers(HttpMethod.POST, "/api/v1/integrations/google/notifications").permitAll()
                        .anyRequest().authenticated())
                // 서비스 토큰 검증을 JWT 필터보다 먼저 (텔레그램 경로만 관여)
                .addFilterBefore(new HermesServiceTokenFilter(hermesProperties.serviceToken(), objectMapper),
                        UsernamePasswordAuthenticationFilter.class)
                // 에이전트 토큰(X-Agent-Token, architecture/23 §3.1) — 서비스 토큰을 대체하지 않고 추가.
                // HermesServiceTokenFilter 바로 다음 순번에 둬서 서비스 토큰 검증이 항상 먼저 끝나게
                // 보장한다(이 필터가 관여하는 /integrations/telegram/** 경로는 JWT 를 쓰지 않으므로
                // JwtAuthenticationFilter 와의 상대 순서는 기능적으로 의미가 없다 — 신경 쓸 지점은
                // "서비스 토큰 필터가 먼저"뿐이다).
                .addFilterAfter(new AgentTokenFilter(agentIdentityResolver, objectMapper),
                        HermesServiceTokenFilter.class)
                .addFilterBefore(new JwtAuthenticationFilter(jwtProvider),
                        UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of(
                HttpMethod.GET.name(), HttpMethod.POST.name(), HttpMethod.PUT.name(),
                HttpMethod.PATCH.name(), HttpMethod.DELETE.name(), HttpMethod.OPTIONS.name()));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
