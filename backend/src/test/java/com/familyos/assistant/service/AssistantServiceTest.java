package com.familyos.assistant.service;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.assistant.config.AssistantProperties;
import com.familyos.assistant.dto.AssistantMessageResponse;
import com.familyos.assistant.entity.AssistantConversation;
import com.familyos.assistant.entity.AssistantMessage;
import com.familyos.assistant.entity.MessageRole;
import com.familyos.assistant.entity.MessageStatus;
import com.familyos.assistant.repository.AssistantConversationRepository;
import com.familyos.assistant.repository.AssistantMessageRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AssistantService(architecture/23 §4.2·§7.4): /chat 의 USER 저장→위임→세션id 저장→결과 저장,
 * 사람별 동시 1건 잠금(409), 미설정(409), 오류 저장, 본인 메시지만 조회, "새 대화" 후 세션 미전달.
 * Hermes 실제 호출({@link HermesChatClient})은 mock — 그 자체의 SSE 파싱·타임아웃·취소는
 * {@link HermesChatClientTest} 가 다룬다.
 */
@ExtendWith(MockitoExtension.class)
class AssistantServiceTest {

    private static final Long PERSON_ID = 5L;
    private static final Long FAMILY_ID = 1L;
    private static final AuthUser USER = new AuthUser(PERSON_ID, null, FAMILY_ID, FamilyRole.PARENT);
    private static final AssistantProperties.Agent AGENT =
            new AssistantProperties.Agent(PERSON_ID, "http://hermes.local:8651", "api-key", "mcp-token");

    @Mock AssistantConversationRepository conversationRepository;
    @Mock AssistantMessageRepository messageRepository;
    @Mock AgentIdentityResolver agentIdentityResolver;
    @Mock HermesChatClient hermesChatClient;

    AssistantService service;
    AtomicLong idSeq = new AtomicLong(100);

    @BeforeEach
    void setUp() {
        AssistantProperties properties = new AssistantProperties(List.of(), Duration.ofSeconds(2), Duration.ofSeconds(30));
        service = new AssistantService(conversationRepository, messageRepository, agentIdentityResolver,
                hermesChatClient, properties);
        FamilyContext.set(USER);
        lenient().when(agentIdentityResolver.agentFor(PERSON_ID)).thenReturn(Optional.of(AGENT));
        // save() 는 호출된 엔티티에 id 를 채워 그대로 반환한다(Mockito 기본은 null 반환이라 saved.getId() 가 NPE 남).
        lenient().when(messageRepository.save(any(AssistantMessage.class))).thenAnswer(inv -> {
            AssistantMessage m = inv.getArgument(0);
            ReflectionTestUtils.setField(m, "id", idSeq.incrementAndGet());
            return m;
        });
        lenient().when(conversationRepository.save(any(AssistantConversation.class))).thenAnswer(inv -> {
            AssistantConversation c = inv.getArgument(0);
            if (c.getId() == null) {
                ReflectionTestUtils.setField(c, "id", idSeq.incrementAndGet());
            }
            return c;
        });
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private AssistantConversation newConversationEntity(@org.jspecify.annotations.Nullable String sessionId) {
        AssistantConversation c = new AssistantConversation(FAMILY_ID, PERSON_ID);
        ReflectionTestUtils.setField(c, "id", idSeq.incrementAndGet());
        if (sessionId != null) {
            c.setHermesSessionId(sessionId);
        }
        return c;
    }

    /** ASSISTANT 메시지가 저장될 때까지 기다린다(백그라운드 스레드에서 끝남). */
    private CountDownLatch latchOnAssistantSave() {
        CountDownLatch latch = new CountDownLatch(1);
        lenient().when(messageRepository.save(any(AssistantMessage.class))).thenAnswer(inv -> {
            AssistantMessage m = inv.getArgument(0);
            ReflectionTestUtils.setField(m, "id", idSeq.incrementAndGet());
            if (m.getRole() == MessageRole.ASSISTANT) {
                latch.countDown();
            }
            return m;
        });
        return latch;
    }

    @Test
    void 비서가_설정되지_않았으면_409_ASSISTANT_NOT_CONFIGURED() {
        when(agentIdentityResolver.agentFor(PERSON_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.chat("안녕"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CONFLICT);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void chat은_USER_메시지를_먼저_저장한다() throws Exception {
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(newConversationEntity(null)));
        when(hermesChatClient.stream(eq(AGENT.baseUrl()), eq(AGENT.apiKey()), eq(PERSON_ID), any(), withTimePrefix("안녕"),
                any(Duration.class), any(), any()))
                .thenReturn(new HermesChatClient.Result("응답", "sess-1", false));
        CountDownLatch latch = latchOnAssistantSave();

        SseEmitter emitter = service.chat("안녕");

        assertThat(emitter).isNotNull();
        ArgumentCaptor<AssistantMessage> captor = ArgumentCaptor.forClass(AssistantMessage.class);
        verify(messageRepository).save(captor.capture());
        assertThat(captor.getValue().getRole()).isEqualTo(MessageRole.USER);
        assertThat(captor.getValue().getContent()).isEqualTo("안녕");
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void 같은_사람이_진행중이면_두번째_호출은_409_ASSISTANT_BUSY() throws Exception {
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(newConversationEntity(null)));
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(hermesChatClient.stream(any(), any(), any(), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            entered.countDown();
            release.await(2, TimeUnit.SECONDS); // 첫 요청을 "진행 중" 상태로 묶어둔다
            return new HermesChatClient.Result("응답", null, false);
        });

        service.chat("첫번째"); // 진행 중 상태로 만든다
        assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue(); // 백그라운드 스레드가 실제로 호출 중인지 확인

        assertThatThrownBy(() -> service.chat("두번째"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CONFLICT);

        release.countDown(); // 백그라운드 스레드 정리
    }

    @Test
    void 세션id가_바뀌면_대화에_저장한다() throws Exception {
        AssistantConversation conversation = newConversationEntity(null);
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(conversation));
        when(hermesChatClient.stream(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new HermesChatClient.Result("응답", "new-session-id", false));
        CountDownLatch latch = latchOnAssistantSave();

        service.chat("질문");
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssistantConversation> captor = ArgumentCaptor.forClass(AssistantConversation.class);
        verify(conversationRepository).save(captor.capture());
        assertThat(captor.getValue().getHermesSessionId()).isEqualTo("new-session-id");
    }

    @Test
    void Hermes_호출_실패시_ERROR로_저장하고_예외를_노출하지_않는다() throws Exception {
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(newConversationEntity(null)));
        when(hermesChatClient.stream(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new HermesChatClient.HermesCallException("비서에 연결할 수 없어요."));
        CountDownLatch latch = latchOnAssistantSave();

        service.chat("질문");
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssistantMessage> captor = ArgumentCaptor.forClass(AssistantMessage.class);
        verify(messageRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        AssistantMessage assistantMsg = captor.getAllValues().stream()
                .filter(m -> m.getRole() == MessageRole.ASSISTANT).findFirst().orElseThrow();
        assertThat(assistantMsg.getStatus()).isEqualTo(MessageStatus.ERROR);
    }

    @Test
    void messages는_beforeId_페이지를_오름차순으로_돌려준다() {
        AssistantConversation conversation = newConversationEntity(null);
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(conversation));
        AssistantMessage m2 = new AssistantMessage(FAMILY_ID, conversation.getId(), PERSON_ID, MessageRole.ASSISTANT, "둘", MessageStatus.DONE);
        ReflectionTestUtils.setField(m2, "id", 20L);
        ReflectionTestUtils.setField(m2, "createdAt", Instant.now());
        AssistantMessage m1 = new AssistantMessage(FAMILY_ID, conversation.getId(), PERSON_ID, MessageRole.USER, "하나", MessageStatus.DONE);
        ReflectionTestUtils.setField(m1, "id", 19L);
        ReflectionTestUtils.setField(m1, "createdAt", Instant.now());
        // repository 는 id 내림차순으로 준다 — 서비스가 오름차순으로 뒤집어야 한다
        when(messageRepository.findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                eq(conversation.getId()), eq(PERSON_ID), anyLong(), any()))
                .thenReturn(List.of(m2, m1));

        List<AssistantMessageResponse> result = service.messages(null, 50);

        assertThat(result).extracting(AssistantMessageResponse::id).containsExactly(19L, 20L);
        // 본인(person_id) 조건이 쿼리에 실제로 전달되는지 확인 — 사생활(architecture/23 §4.1)
        verify(messageRepository).findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                eq(conversation.getId()), eq(PERSON_ID), anyLong(), any());
    }

    // ---- C-4 §3.3 M3: limit 1~100 보정 ----

    @Test
    void messages의_limit은_1에서_100사이로_보정된다() {
        AssistantConversation conversation = newConversationEntity(null);
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(conversation));
        when(messageRepository.findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(any(), any(), anyLong(), any()))
                .thenReturn(List.of());
        ArgumentCaptor<org.springframework.data.domain.Pageable> pageableCaptor =
                ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);

        service.messages(null, 0);
        verify(messageRepository).findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                eq(conversation.getId()), eq(PERSON_ID), anyLong(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(1);

        org.mockito.Mockito.clearInvocations(messageRepository);
        service.messages(null, -1);
        verify(messageRepository).findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                eq(conversation.getId()), eq(PERSON_ID), anyLong(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(1);

        org.mockito.Mockito.clearInvocations(messageRepository);
        service.messages(null, 1000);
        verify(messageRepository).findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                eq(conversation.getId()), eq(PERSON_ID), anyLong(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);
    }

    @Test
    void 대화가_없으면_messages는_빈_목록() {
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.empty());

        assertThat(service.messages(null, 50)).isEmpty();
        verify(messageRepository, never()).findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                any(), any(), any(), any());
    }

    @Test
    void 새_대화_다음_chat은_이전_세션id를_보내지_않는다() throws Exception {
        AssistantConversation oldConversation = newConversationEntity("old-session");
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(oldConversation)) // newConversation() 호출 시점
                .thenReturn(Optional.empty());             // 그 다음 chat() 호출 시점 — 닫혔으므로 새로 만듦
        when(hermesChatClient.stream(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new HermesChatClient.Result("응답", null, false));
        CountDownLatch latch = latchOnAssistantSave();

        service.newConversation();
        verify(conversationRepository).save(argThatClosed());

        service.chat("다음 질문");
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();

        verify(hermesChatClient).stream(eq(AGENT.baseUrl()), eq(AGENT.apiKey()), eq(PERSON_ID),
                eq(null), withTimePrefix("다음 질문"), any(Duration.class), any(), any());
    }

    private AssistantConversation argThatClosed() {
        return org.mockito.ArgumentMatchers.argThat(c -> c.getClosedAt() != null);
    }

    // ---- HF-2 D2: Hermes 로 보내는 텍스트에만 "[지금: …]" 접두사가 붙는다 ----

    /** Hermes 로 보낸 텍스트가 "[지금: …] 한국 시간]\n" + 원문으로 끝나는지 느슨하게 확인(시각은 테스트 시점마다 다름). */
    private static String withTimePrefix(String originalText) {
        return argThat(s -> s != null && s.startsWith("[지금: ") && s.endsWith(" 한국 시간]\n" + originalText));
    }

    @Test
    void Hermes로_보내는_텍스트에만_지금_접두사가_붙고_저장_메시지는_원문이다() throws Exception {
        when(conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(newConversationEntity(null)));
        when(hermesChatClient.stream(any(), any(), any(), any(), withTimePrefix("점심 12000원"), any(Duration.class), any(), any()))
                .thenReturn(new HermesChatClient.Result("응답", null, false));
        CountDownLatch latch = latchOnAssistantSave();

        service.chat("점심 12000원");
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();

        // USER 저장 메시지는 원문 그대로(접두사 없음) — chat()에서 Hermes 호출보다 먼저 저장된다.
        ArgumentCaptor<AssistantMessage> captor = ArgumentCaptor.forClass(AssistantMessage.class);
        verify(messageRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        AssistantMessage userMsg = captor.getAllValues().stream()
                .filter(m -> m.getRole() == MessageRole.USER).findFirst().orElseThrow();
        assertThat(userMsg.getContent()).isEqualTo("점심 12000원");
        verify(hermesChatClient).stream(any(), any(), any(), any(), withTimePrefix("점심 12000원"), any(Duration.class), any(), any());
    }
}
