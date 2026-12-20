package com.familyos.assistant.service;

import com.familyos.assistant.AgentIdentityResolver;
import com.familyos.assistant.config.AssistantProperties;
import com.familyos.assistant.dto.AssistantMessageResponse;
import com.familyos.assistant.dto.AssistantStatusResponse;
import com.familyos.assistant.entity.AssistantConversation;
import com.familyos.assistant.entity.AssistantMessage;
import com.familyos.assistant.entity.MessageRole;
import com.familyos.assistant.entity.MessageStatus;
import com.familyos.assistant.repository.AssistantConversationRepository;
import com.familyos.assistant.repository.AssistantMessageRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 앱 채팅(architecture/23 §4) — 사람별 Hermes 직접 연결. SSE 중계·세션 이어 말하기·사람별 동시 1건 잠금.
 */
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final AssistantConversationRepository conversationRepository;
    private final AssistantMessageRepository messageRepository;
    private final AgentIdentityResolver agentIdentityResolver;
    private final HermesChatClient hermesChatClient;
    private final AssistantProperties properties;

    /** 사람별 동시 1건 — 메모리 내(§4.2 "같은 사람의 요청이 진행 중이면 409"). */
    private final Set<Long> busyPersons = ConcurrentHashMap.newKeySet();

    public AssistantService(AssistantConversationRepository conversationRepository,
                            AssistantMessageRepository messageRepository,
                            AgentIdentityResolver agentIdentityResolver,
                            HermesChatClient hermesChatClient,
                            AssistantProperties properties) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.agentIdentityResolver = agentIdentityResolver;
        this.hermesChatClient = hermesChatClient;
        this.properties = properties;
    }

    public AssistantStatusResponse status() {
        Long personId = FamilyContext.getPersonId();
        return new AssistantStatusResponse(agentIdentityResolver.agentFor(personId).isPresent());
    }

    /**
     * id 내림차순 beforeId(exclusive) 페이지를 가져와 오름차순으로 반환. 본인 대화만(사생활).
     * {@code limit} 은 1~100으로 보정한다(C-4 M3) — 범위 밖은 400이 아니라 조용히 자른다.
     */
    public List<AssistantMessageResponse> messages(@Nullable Long beforeId, int limit) {
        AuthUser user = FamilyContext.require();
        Optional<AssistantConversation> conversation = currentConversation(user);
        if (conversation.isEmpty()) {
            return List.of();
        }
        int clampedLimit = Math.clamp(limit, 1, 100);
        long before = beforeId != null ? beforeId : Long.MAX_VALUE;
        List<AssistantMessage> page = messageRepository.findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
                conversation.get().getId(), user.personId(), before, PageRequest.of(0, clampedLimit));
        List<AssistantMessage> ascending = new ArrayList<>(page);
        Collections.reverse(ascending);
        return ascending.stream().map(this::toResponse).toList();
    }

    /** 현재 대화를 닫는다 — 다음 {@link #chat} 은 새 Hermes 세션으로 시작한다. */
    public void newConversation() {
        AuthUser user = FamilyContext.require();
        currentConversation(user).ifPresent(c -> {
            c.close(Instant.now());
            conversationRepository.save(c);
        });
    }

    public SseEmitter chat(String text) {
        AuthUser user = FamilyContext.require();
        Long personId = user.personId();
        AssistantProperties.Agent agent = agentIdentityResolver.agentFor(personId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT,
                        "아직 비서가 연결되지 않았어요.", "ASSISTANT_NOT_CONFIGURED"));
        if (!busyPersons.add(personId)) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "이미 처리 중인 요청이 있어요. 잠시 후 다시 시도해주세요.", "ASSISTANT_BUSY");
        }

        SseEmitter emitter = new SseEmitter(0L); // Spring 자체 타임아웃 비활성 — HermesChatClient 가 직접 강제
        try {
            AssistantConversation conversation = currentOrNewConversation(user);
            messageRepository.save(new AssistantMessage(user.familyId(), conversation.getId(), personId,
                    MessageRole.USER, text, MessageStatus.DONE));

            Thread worker = new Thread(() -> runChat(user, agent, conversation, text, emitter),
                    "assistant-chat-p" + personId);
            worker.setDaemon(true);
            worker.start();
        } catch (RuntimeException e) {
            busyPersons.remove(personId);
            throw e;
        }
        return emitter;
    }

    // ---- 내부 ----

    private void runChat(AuthUser user, AssistantProperties.Agent agent, AssistantConversation conversation,
                         String text, SseEmitter emitter) {
        Long personId = user.personId();
        AtomicBoolean clientGone = new AtomicBoolean(false);
        // [C-4 §3.3 M1] clientGone이 처음 true가 되는 그 순간 Hermes 취소 핸들을 호출한다 — delta가
        // 전혀 안 와도(가짜/느린 Hermes) 곧바로 끊어 잠금(busyPersons)을 즉시 푼다. 핸들은 stream()
        // 호출 시 cancelHandle에 채워진다(그 전까지는 no-op).
        AtomicReference<Runnable> cancelHandle = new AtomicReference<>(() -> {});
        Runnable onGone = () -> {
            if (clientGone.compareAndSet(false, true)) {
                cancelHandle.get().run();
            }
        };
        emitter.onCompletion(onGone);
        emitter.onTimeout(onGone);
        emitter.onError(ex -> onGone.run());

        ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "assistant-heartbeat-p" + personId);
            t.setDaemon(true);
            return t;
        });
        long heartbeatSeconds = Math.max(1, properties.heartbeatInterval().toSeconds());
        heartbeat.scheduleAtFixedRate(() -> {
            if (!clientGone.get()) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (Exception e) {
                    onGone.run();
                }
            }
        }, heartbeatSeconds, heartbeatSeconds, TimeUnit.SECONDS);

        StringBuilder full = new StringBuilder();
        try {
            // [HF-2 D2] Hermes로 보내는 텍스트에만 현재 시각을 붙인다 — DB 저장(chat()에서 이미 완료)과
            // 화면 표시는 원문 `text` 그대로다.
            String textForHermes = AssistantTimeContext.prefix(ZonedDateTime.now(KST)) + text;
            HermesChatClient.Result result = hermesChatClient.stream(
                    agent.baseUrl(), agent.apiKey(), personId, conversation.getHermesSessionId(),
                    textForHermes, properties.hermesTimeout(),
                    delta -> {
                        full.append(delta);
                        if (clientGone.get()) {
                            return true;
                        }
                        try {
                            emitter.send(SseEmitter.event().name("delta").data(Map.of("text", delta)));
                            return false;
                        } catch (Exception e) {
                            onGone.run();
                            return true;
                        }
                    },
                    cancelHandle::set);

            if (result.sessionId() != null && !result.sessionId().equals(conversation.getHermesSessionId())) {
                conversation.setHermesSessionId(result.sessionId());
                conversationRepository.save(conversation);
            }

            MessageStatus status = (result.interrupted() || clientGone.get())
                    ? MessageStatus.INTERRUPTED : MessageStatus.DONE;
            AssistantMessage saved = saveAssistantMessage(user, conversation.getId(), full.toString(), status);

            if (!clientGone.get()) {
                if (status == MessageStatus.DONE) {
                    emitter.send(SseEmitter.event().name("done").data(Map.of("messageId", saved.getId())));
                    emitter.complete();
                } else {
                    emitter.send(SseEmitter.event().name("error").data(Map.of("message", "연결이 끊어져 중단했어요.")));
                    emitter.complete();
                }
            }
        } catch (HermesChatClient.HermesCallException e) {
            MessageStatus status = clientGone.get() ? MessageStatus.INTERRUPTED : MessageStatus.ERROR;
            saveAssistantMessage(user, conversation.getId(), full.toString(), status);
            sendErrorAndClose(emitter, clientGone, e.getMessage(), e);
        } catch (Exception e) {
            log.warn("[assistant] 채팅 처리 중 예기치 못한 오류", e);
            saveAssistantMessage(user, conversation.getId(), full.toString(), MessageStatus.ERROR);
            sendErrorAndClose(emitter, clientGone, "비서와 통신 중 오류가 발생했어요.", e);
        } finally {
            heartbeat.shutdownNow();
            busyPersons.remove(personId);
        }
    }

    private void sendErrorAndClose(SseEmitter emitter, AtomicBoolean clientGone, String message, Exception cause) {
        if (clientGone.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name("error").data(Map.of("message", message)));
        } catch (Exception ignore) {
            // 이미 끊긴 연결 — 전송 실패는 무시
        }
        emitter.completeWithError(cause);
    }

    private AssistantMessage saveAssistantMessage(AuthUser user, Long conversationId, String content, MessageStatus status) {
        return messageRepository.save(new AssistantMessage(
                user.familyId(), conversationId, user.personId(), MessageRole.ASSISTANT, content, status));
    }

    private Optional<AssistantConversation> currentConversation(AuthUser user) {
        return conversationRepository.findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(
                user.familyId(), user.personId());
    }

    private AssistantConversation currentOrNewConversation(AuthUser user) {
        return currentConversation(user)
                .orElseGet(() -> conversationRepository.save(
                        new AssistantConversation(user.familyId(), user.personId())));
    }

    private AssistantMessageResponse toResponse(AssistantMessage m) {
        return new AssistantMessageResponse(m.getId(), m.getRole().name(), m.getContent(),
                m.getStatus().name(), m.getCreatedAt());
    }
}
