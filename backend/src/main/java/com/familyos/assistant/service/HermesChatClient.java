package com.familyos.assistant.service;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Hermes {@code POST /v1/chat/completions}(stream) 호출 전담(architecture/23 §4.2).
 *
 * <p>JDK {@link HttpClient} + {@code BodyHandlers.ofLines()} 만 쓴다(새 의존성 없음). 전체 응답
 * 대기 한도({@code timeout})는 별도 스레드에서 {@link Future#get(long, TimeUnit)}로 강제하고,
 * 타임아웃·클라이언트 연결 끊김(콜백이 {@code true} 반환) 모두 응답 스트림을 직접 {@code close()}해
 * Hermes 쪽 요청을 취소한다. Hermes 원문 오류·API 키는 예외 메시지에 담지 않는다(사람이 읽을 문구만).
 *
 * <p>(C-4 §3.3 M1) {@code cancelReceiver} 로 취소 핸들({@code Runnable})을 호출부에 즉시(블로킹 전)
 * 넘겨준다 — Hermes 가 delta 를 전혀 안 보내 {@link #doStream} 이 {@code lines.iterator().hasNext()}
 * 에서 블로킹 중이어도, 호출부가 (emitter 완료·오류·타임아웃·하트비트 실패 등 언제든) 이 핸들을
 * 직접 호출하면 응답 스트림이 즉시 닫혀 대기가 풀린다 — delta 가 도착해야만 멈추던 기존 한계를 없앤다.
 */
@Component
public class HermesChatClient {

    private static final Logger log = LoggerFactory.getLogger(HermesChatClient.class);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public HermesChatClient(ObjectMapper objectMapper) {
        this.httpClient = HttpClient.newBuilder().build();
        this.objectMapper = objectMapper;
    }

    /** 델타 1건을 수신했을 때 호출. {@code true} 를 반환하면 스트리밍을 멈춘다(클라이언트 연결 끊김). */
    public interface DeltaSink {
        boolean accept(String deltaText);
    }

    public record Result(String fullText, @Nullable String sessionId, boolean interrupted) {
    }

    /** 사람이 읽을 문구만 담는다 — Hermes 원문·API 키는 절대 포함하지 않는다. */
    public static final class HermesCallException extends RuntimeException {
        public HermesCallException(String message) {
            super(message);
        }

        public HermesCallException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public Result stream(String baseUrl, String apiKey, Long personId, @Nullable String sessionId,
                         String userText, Duration timeout, DeltaSink sink, Consumer<Runnable> cancelReceiver) {
        AtomicReference<HttpResponse<Stream<String>>> responseRef = new AtomicReference<>();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        // [M1] 호출부가 아무 때나(블로킹 중이어도) 부를 수 있는 취소 핸들 — responseRef 가 아직 없으면
        // cancelled 플래그만 세우고, doStream 이 응답을 연결한 직후 그 플래그를 보고 즉시 닫는다.
        cancelReceiver.accept(() -> {
            cancelled.set(true);
            cancel(responseRef);
        });
        ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "hermes-chat-io-p" + personId);
            t.setDaemon(true);
            return t;
        });
        try {
            Future<Result> future = exec.submit(
                    () -> doStream(baseUrl, apiKey, personId, sessionId, userText, sink, responseRef, cancelled));
            try {
                return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                cancel(responseRef);
                throw new HermesCallException("비서 응답이 너무 오래 걸려서 중단했어요.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                cancel(responseRef);
                throw new HermesCallException("요청이 중단됐어요.", e);
            } catch (ExecutionException e) {
                cancel(responseRef);
                Throwable cause = e.getCause();
                throw (cause instanceof HermesCallException hce) ? hce
                        : new HermesCallException("비서와 연결할 수 없어요.", cause);
            }
        } finally {
            exec.shutdownNow();
        }
    }

    private void cancel(AtomicReference<HttpResponse<Stream<String>>> responseRef) {
        HttpResponse<Stream<String>> response = responseRef.get();
        if (response != null) {
            try {
                response.body().close();
            } catch (Exception e) {
                log.debug("[assistant] Hermes 응답 스트림 종료 중 무시 가능한 예외", e);
            }
        }
    }

    private Result doStream(String baseUrl, String apiKey, Long personId, @Nullable String sessionId,
                            String userText, DeltaSink sink,
                            AtomicReference<HttpResponse<Stream<String>>> responseRef, AtomicBoolean cancelled) {
        String requestBody = objectMapper.writeValueAsString(Map.of(
                "model", "hermes-agent",
                "stream", true,
                "messages", List.of(Map.of("role", "user", "content", userText))));

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/chat/completions"))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("X-Hermes-Session-Key", "familyos-p" + personId)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody));
        if (sessionId != null && !sessionId.isBlank()) {
            builder.header("X-Hermes-Session-Id", sessionId);
        }

        HttpResponse<Stream<String>> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofLines());
        } catch (IOException e) {
            throw new HermesCallException("비서에 연결할 수 없어요.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HermesCallException("요청이 중단됐어요.", e);
        }
        responseRef.set(response);
        if (cancelled.get()) {
            // [M1] cancel()이 이 지점 전에 이미 불렸다 — responseRef가 비어 있어 그때는 아무 일도
            // 못 했으니, 연결되자마자 직접 닫는다.
            try {
                response.body().close();
            } catch (Exception e) {
                log.debug("[assistant] Hermes 응답 스트림 종료 중 무시 가능한 예외", e);
            }
            return new Result("", sessionId, true);
        }

        if (response.statusCode() >= 400) {
            response.body().close();
            throw new HermesCallException("비서가 요청을 처리하지 못했어요.");
        }

        String newSessionId = response.headers().firstValue("X-Hermes-Session-Id").orElse(sessionId);
        StringBuilder full = new StringBuilder();
        boolean interrupted = false;
        try (Stream<String> lines = response.body()) {
            Iterator<String> it = lines.iterator();
            while (it.hasNext()) {
                String line = it.next();
                if (!line.startsWith("data:")) {
                    continue;
                }
                String payload = line.substring("data:".length()).trim();
                if (payload.equals("[DONE]")) {
                    break;
                }
                String delta = extractDelta(payload);
                if (delta == null || delta.isEmpty()) {
                    continue;
                }
                full.append(delta);
                if (sink.accept(delta)) {
                    interrupted = true;
                    break;
                }
            }
        } catch (RuntimeException e) {
            // 취소를 위해 stream()이 response.body().close() 를 호출하면 반복 중 예외가 날 수 있다 —
            // 그때까지 모은 텍스트는 그대로 반환(호출부가 INTERRUPTED 로 저장).
            return new Result(full.toString(), newSessionId, true);
        }
        return new Result(full.toString(), newSessionId, interrupted);
    }

    private @Nullable String extractDelta(String jsonPayload) {
        try {
            JsonNode node = objectMapper.readTree(jsonPayload);
            JsonNode choices = node.get("choices");
            if (choices == null || !choices.isArray() || choices.isEmpty()) {
                return null;
            }
            JsonNode delta = choices.get(0).get("delta");
            if (delta == null) {
                return null;
            }
            JsonNode content = delta.get("content");
            return (content == null || content.isNull()) ? null : content.asString();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
