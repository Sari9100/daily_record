package com.familyos.assistant.config;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/**
 * 구성원별 Hermes 직접 연결 설정({@code familyos.assistant.agents[]}, architecture/23 §3.1·§4).
 *
 * <p>비어 있어도({@code agents=[]}) 앱 기동은 정상이고, 채팅만 "사용 불가"(409
 * {@code ASSISTANT_NOT_CONFIGURED})가 된다. 유효성(중복 mcp-token, 존재하지 않는 person-id)은
 * {@link com.familyos.assistant.AgentIdentityResolver} 가 기동 시 걸러내고 경고 로그만 남긴다
 * (기동 자체는 막지 않음).
 *
 * @param agents            person 별 에이전트 설정 목록(.env {@code FAMILYOS_ASSISTANT_AGENTS_0_*}, {@code _1_*}...)
 * @param hermesTimeout     Hermes 응답 전체 대기 한도(§4.2 "5분 타임아웃") — 테스트에서 짧게 오버라이드
 * @param heartbeatInterval SSE 하트비트(`: ping`) 주기(§4.2 "15초")
 */
@ConfigurationProperties(prefix = "familyos.assistant")
public record AssistantProperties(
        List<Agent> agents,
        @DefaultValue("PT5M") Duration hermesTimeout,
        @DefaultValue("PT15S") Duration heartbeatInterval
) {

    public AssistantProperties {
        agents = agents == null ? List.of() : List.copyOf(agents);
    }

    /**
     * @param personId 이 에이전트가 대행하는 Person.id
     * @param baseUrl  해당 person 의 Hermes 프로필 API 서버 base URL (호스트, {@code http://host.docker.internal:{port}})
     * @param apiKey   Hermes API 서버 인증 키({@code Authorization: Bearer}) — 챗 API(C-2)가 사용
     * @param mcpToken MCP(family-os-mcp) → family-os-api 신원 토큰({@code X-Agent-Token}) — {@link
     *                 com.familyos.assistant.AgentIdentityResolver} 가 이 값으로 들어오는 요청을 person 으로 환원
     */
    public record Agent(
            @Nullable Long personId,
            @Nullable String baseUrl,
            @Nullable String apiKey,
            @Nullable String mcpToken
    ) {
        public boolean isComplete() {
            return personId != null
                    && baseUrl != null && !baseUrl.isBlank()
                    && apiKey != null && !apiKey.isBlank()
                    && mcpToken != null && !mcpToken.isBlank();
        }
    }
}
