package com.familyos.assistant.service;

import com.familyos.assistant.entity.AssistantConversation;
import com.familyos.assistant.entity.AssistantMessage;
import com.familyos.assistant.entity.MessageRole;
import com.familyos.assistant.entity.MessageStatus;
import com.familyos.assistant.repository.AssistantConversationRepository;
import com.familyos.assistant.repository.AssistantMessageRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-4 §9-2 "사생활(공백 a)": A의 대화가 있을 때 B로 {@link AssistantService#messages} 를 부르면
 * 빈 목록이고, B가 {@link AssistantService#newConversation} 을 불러도 A의(열린) 대화는 닫히지 않는다 —
 * 두 메서드 모두 {@code (family_id, person_id)} 로 조회·조작하므로 {@code webEnvironment=NONE} 그대로
 * 돌아간다(O6 — {@code AgentActorResolver} 를 거치지 않는 경로라 애초에 영향받지 않는다).
 */
class AssistantPrivacyIntegrationTest extends AbstractIntegrationTest {

    @Autowired AssistantService assistantService;
    @Autowired AssistantConversationRepository conversationRepository;
    @Autowired AssistantMessageRepository messageRepository;
    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;

    private Long familyId;
    private Long personA;
    private Long personB;

    @BeforeEach
    void setUp() {
        familyId = familyRepository.saveAndFlush(new Family("가족")).getId();
        personA = personRepository.saveAndFlush(new Person("에이", null, null)).getId();
        personB = personRepository.saveAndFlush(new Person("비", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(
                family, personRepository.findById(personA).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(
                family, personRepository.findById(personB).orElseThrow(), FamilyRole.PARENT, Instant.now()));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void B로_messages를_부르면_A의_대화는_안_보인다() {
        AssistantConversation convoA = conversationRepository.saveAndFlush(new AssistantConversation(familyId, personA));
        messageRepository.saveAndFlush(new AssistantMessage(
                familyId, convoA.getId(), personA, MessageRole.USER, "A의 메시지", MessageStatus.DONE));

        FamilyContext.set(new AuthUser(personB, 1L, familyId, FamilyRole.PARENT));
        assertThat(assistantService.messages(null, 50)).isEmpty();
    }

    @Test
    void B의_newConversation은_A의_열린_대화를_닫지_않는다() {
        AssistantConversation convoA = conversationRepository.saveAndFlush(new AssistantConversation(familyId, personA));

        FamilyContext.set(new AuthUser(personB, 1L, familyId, FamilyRole.PARENT));
        assistantService.newConversation(); // B 에게는 열린 대화가 없어 아무 일도 안 일어나야 한다.

        AssistantConversation reloaded = conversationRepository.findById(convoA.getId()).orElseThrow();
        assertThat(reloaded.getClosedAt()).isNull();
    }
}
