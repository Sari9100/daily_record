package com.familyos.assistant;

import com.familyos.assistant.config.AssistantProperties;
import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * architecture/23 §3.1·§7.1: 유효 토큰 → 사람, 무효 → empty, 중복 토큰 설정 → 무시+경고, 빈 설정.
 */
@ExtendWith(MockitoExtension.class)
class AgentIdentityResolverTest {

    private static final Long PERSON_1 = 1L;
    private static final Long PERSON_2 = 2L;
    private static final Long FAMILY_ID = 1L;
    private static final String TOKEN_1 = "a".repeat(64);
    private static final String TOKEN_2 = "b".repeat(64);

    @Mock FamilyMembershipRepository membershipRepository;

    private AgentIdentityResolver resolverFor(List<AssistantProperties.Agent> agents) {
        AssistantProperties properties = new AssistantProperties(agents, Duration.ofMinutes(5), Duration.ofSeconds(15));
        AgentIdentityResolver resolver = new AgentIdentityResolver(properties, membershipRepository);
        resolver.onReady();
        return resolver;
    }

    private FamilyMembership membershipOf(Long personId) {
        Family family = new Family("우리집");
        ReflectionTestUtils.setField(family, "id", FAMILY_ID);
        return new FamilyMembership(family, new Person("사람" + personId, null, null),
                FamilyRole.PARENT, Instant.now());
    }

    @Test
    void 빈_설정이면_기동은_정상이고_모든_토큰은_empty() {
        AgentIdentityResolver resolver = resolverFor(List.of());
        assertThat(resolver.resolveByToken(TOKEN_1)).isEmpty();
        assertThat(resolver.agentFor(PERSON_1)).isEmpty();
    }

    @Test
    void 유효_토큰은_person으로_해석된다() {
        when(membershipRepository.findByPerson_Id(PERSON_1)).thenReturn(List.of(membershipOf(PERSON_1)));
        AgentIdentityResolver resolver = resolverFor(
                List.of(new AssistantProperties.Agent(PERSON_1, "http://host:8651", "api-key", TOKEN_1)));

        Optional<AuthUser> result = resolver.resolveByToken(TOKEN_1);

        assertThat(result).isPresent();
        assertThat(result.get().personId()).isEqualTo(PERSON_1);
        assertThat(result.get().familyId()).isEqualTo(FAMILY_ID);
        assertThat(result.get().role()).isEqualTo(FamilyRole.PARENT);
    }

    @Test
    void 무효_토큰은_empty() {
        when(membershipRepository.findByPerson_Id(PERSON_1)).thenReturn(List.of(membershipOf(PERSON_1)));
        AgentIdentityResolver resolver = resolverFor(
                List.of(new AssistantProperties.Agent(PERSON_1, "http://host:8651", "api-key", TOKEN_1)));

        assertThat(resolver.resolveByToken("완전히-다른-토큰")).isEmpty();
    }

    @Test
    void mcp_token이_중복된_항목은_둘다_무시하고_경고로그만_남기고_기동은_막지_않는다() {
        // 중복 토큰 검사가 구성원 검증보다 먼저라 membershipRepository 는 호출되지 않는다 — stub 불필요.
        AgentIdentityResolver resolver = resolverFor(List.of(
                new AssistantProperties.Agent(PERSON_1, "http://host:8651", "api-key-1", TOKEN_1),
                new AssistantProperties.Agent(PERSON_2, "http://host:8652", "api-key-2", TOKEN_1))); // 같은 토큰

        assertThat(resolver.resolveByToken(TOKEN_1)).isEmpty();
        assertThat(resolver.agentFor(PERSON_1)).isEmpty();
        assertThat(resolver.agentFor(PERSON_2)).isEmpty();
    }

    @Test
    void person_id가_실제_구성원이_아니면_무시한다() {
        when(membershipRepository.findByPerson_Id(PERSON_1)).thenReturn(List.of()); // 구성원 아님
        AgentIdentityResolver resolver = resolverFor(
                List.of(new AssistantProperties.Agent(PERSON_1, "http://host:8651", "api-key", TOKEN_1)));

        assertThat(resolver.resolveByToken(TOKEN_1)).isEmpty();
    }

    @Test
    void 설정이_불완전한_항목은_무시한다() {
        AgentIdentityResolver resolver = resolverFor(
                List.of(new AssistantProperties.Agent(PERSON_1, "http://host:8651", "api-key", null))); // mcpToken 없음

        assertThat(resolver.agentFor(PERSON_1)).isEmpty();
    }

    @Test
    void 중복_없이_유효한_두_agent는_각자_독립적으로_동작한다() {
        when(membershipRepository.findByPerson_Id(PERSON_1)).thenReturn(List.of(membershipOf(PERSON_1)));
        when(membershipRepository.findByPerson_Id(PERSON_2)).thenReturn(List.of(membershipOf(PERSON_2)));
        AgentIdentityResolver resolver = resolverFor(List.of(
                new AssistantProperties.Agent(PERSON_1, "http://host:8651", "api-key-1", TOKEN_1),
                new AssistantProperties.Agent(PERSON_2, "http://host:8652", "api-key-2", TOKEN_2)));

        assertThat(resolver.resolveByToken(TOKEN_1).map(AuthUser::personId)).contains(PERSON_1);
        assertThat(resolver.resolveByToken(TOKEN_2).map(AuthUser::personId)).contains(PERSON_2);
        assertThat(resolver.agentFor(PERSON_1)).isPresent();
        assertThat(resolver.agentFor(PERSON_2)).isPresent();
    }
}
