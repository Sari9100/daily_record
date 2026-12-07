package com.familyos.assistant;

import com.familyos.assistant.config.AssistantProperties;
import com.familyos.common.context.AuthUser;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@code X-Agent-Token} → {@link AuthUser} (architecture/23 §3.1).
 *
 * <p>토큰 비교는 상수시간({@link MessageDigest#isEqual})이며, 일치 여부와 무관하게 유효한 설정
 * 항목 전체를 순회한다(매칭된 인덱스가 응답 시간으로 드러나지 않도록 — 조기 종료하지 않음).
 *
 * <p>기동 시({@link ApplicationReadyEvent}) 설정을 1회 검증한다: {@code mcp-token} 중복, 필드 미설정,
 * {@code person-id} 가 실제 구성원이 아닌 항목은 경고 로그만 남기고 무시한다. 기동 자체는 막지 않는다
 * (빈 목록이어도 앱은 정상 동작 — 채팅만 "사용 불가").
 */
@Component
public class AgentIdentityResolver {

    private static final Logger log = LoggerFactory.getLogger(AgentIdentityResolver.class);

    private final AssistantProperties properties;
    private final FamilyMembershipRepository membershipRepository;

    private volatile List<AssistantProperties.Agent> validAgents = List.of();

    public AgentIdentityResolver(AssistantProperties properties, FamilyMembershipRepository membershipRepository) {
        this.properties = properties;
        this.membershipRepository = membershipRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        validAgents = validate(properties.agents());
    }

    private List<AssistantProperties.Agent> validate(List<AssistantProperties.Agent> agents) {
        Map<String, Integer> tokenCounts = new HashMap<>();
        for (AssistantProperties.Agent agent : agents) {
            if (agent.mcpToken() != null && !agent.mcpToken().isBlank()) {
                tokenCounts.merge(agent.mcpToken(), 1, Integer::sum);
            }
        }

        List<AssistantProperties.Agent> result = new ArrayList<>();
        for (AssistantProperties.Agent agent : agents) {
            if (!agent.isComplete()) {
                log.warn("[assistant] 설정이 불완전한 agent 항목을 무시합니다 (personId={})", agent.personId());
                continue;
            }
            if (tokenCounts.get(agent.mcpToken()) > 1) {
                log.warn("[assistant] mcp-token 이 중복된 agent 항목을 무시합니다 (personId={})", agent.personId());
                continue;
            }
            if (membershipRepository.findByPerson_Id(agent.personId()).isEmpty()) {
                log.warn("[assistant] person-id 가 실제 구성원이 아닌 agent 항목을 무시합니다 (personId={})", agent.personId());
                continue;
            }
            result.add(agent);
        }
        return result;
    }

    /** {@code X-Agent-Token} 헤더 값으로 신원을 조회. 무효하면 empty. */
    public Optional<AuthUser> resolveByToken(String token) {
        byte[] provided = token.getBytes(StandardCharsets.UTF_8);
        AssistantProperties.@Nullable Agent matched = null;
        for (AssistantProperties.Agent agent : validAgents) {
            boolean equal = MessageDigest.isEqual(provided, agent.mcpToken().getBytes(StandardCharsets.UTF_8));
            if (equal) {
                matched = agent; // 끝까지 순회 — 조기 종료하지 않음(타이밍 평탄화)
            }
        }
        if (matched == null) {
            return Optional.empty();
        }
        return toAuthUser(matched);
    }

    /** 챗 API(C-2)에서 로그인한 person 의 에이전트 설정(Hermes base-url·api-key)을 찾는다. */
    public Optional<AssistantProperties.Agent> agentFor(Long personId) {
        return validAgents.stream().filter(a -> a.personId().equals(personId)).findFirst();
    }

    private Optional<AuthUser> toAuthUser(AssistantProperties.Agent agent) {
        return membershipRepository.findByPerson_Id(agent.personId()).stream()
                .findFirst()
                .map(membership -> new AuthUser(
                        agent.personId(), null, membership.getFamily().getId(), membership.getRole()));
    }
}
