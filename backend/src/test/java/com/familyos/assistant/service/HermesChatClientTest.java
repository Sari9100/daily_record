package com.familyos.assistant.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/23 §4.2·§7.4: Hermes 를 로컬 가짜 HTTP 서버(JDK HttpServer)로 대신해 SSE 중계를 검증.
 * delta 누적·[DONE]·세션 id 캡처·오류 상태코드·타임아웃·취소(연결 끊김 시뮬레이션)를 다룬다.
 */
class HermesChatClientTest {

    private final HermesChatClient client = new HermesChatClient(new ObjectMapper());
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String startServer(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", handler);
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void writeSse(OutputStream os, String... dataLines) throws IOException {
        for (String line : dataLines) {
            os.write(("data: " + line + "\n\n").getBytes());
            os.flush();
        }
    }

    @Test
    void delta를_누적하고_세션id를_캡처한다() throws IOException {
        String baseUrl = startServer(exchange -> {
            exchange.getResponseHeaders().add("X-Hermes-Session-Id", "sess-123");
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream os = exchange.getResponseBody()) {
                writeSse(os,
                        "{\"choices\":[{\"delta\":{\"content\":\"안녕\"}}]}",
                        "{\"choices\":[{\"delta\":{\"content\":\"하세요\"}}]}",
                        "[DONE]");
            }
        });

        List<String> received = new ArrayList<>();
        HermesChatClient.Result result = client.stream(baseUrl, "api-key", 1L, null, "안녕",
                Duration.ofSeconds(5), delta -> {
                    received.add(delta);
                    return false;
                }, cancel -> { });

        assertThat(received).containsExactly("안녕", "하세요");
        assertThat(result.sessionId()).isEqualTo("sess-123");
        assertThat(result.interrupted()).isFalse();
    }

    @Test
    void DONE_이후_데이터는_무시한다() throws IOException {
        String baseUrl = startServer(exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream os = exchange.getResponseBody()) {
                writeSse(os,
                        "{\"choices\":[{\"delta\":{\"content\":\"하나\"}}]}",
                        "[DONE]",
                        "{\"choices\":[{\"delta\":{\"content\":\"더_오면_안됨\"}}]}");
            }
        });

        List<String> received = new ArrayList<>();
        client.stream(baseUrl, "api-key", 1L, null, "질문", Duration.ofSeconds(5), delta -> {
            received.add(delta);
            return false;
        }, cancel -> { });

        assertThat(received).containsExactly("하나");
    }

    @Test
    void 기존_세션id가_있으면_헤더로_보낸다() throws IOException {
        AtomicInteger sentSessionHeader = new AtomicInteger(0);
        String baseUrl = startServer(exchange -> {
            String got = exchange.getRequestHeaders().getFirst("X-Hermes-Session-Id");
            if ("prior-session".equals(got)) {
                sentSessionHeader.incrementAndGet();
            }
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream os = exchange.getResponseBody()) {
                writeSse(os, "[DONE]");
            }
        });

        client.stream(baseUrl, "api-key", 1L, "prior-session", "질문", Duration.ofSeconds(5), d -> false, cancel -> { });

        assertThat(sentSessionHeader.get()).isEqualTo(1);
    }

    @Test
    void 오류_상태코드는_사람이_읽을_문구만_담은_예외다() throws IOException {
        String baseUrl = startServer(exchange -> {
            String body = "{\"secret\":\"api-key-should-not-leak\"}";
            exchange.sendResponseHeaders(401, body.length());
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body.getBytes());
            }
        });

        assertThatThrownBy(() -> client.stream(baseUrl, "api-key", 1L, null, "질문", Duration.ofSeconds(5), d -> false, cancel -> { }))
                .isInstanceOf(HermesChatClient.HermesCallException.class)
                .hasMessageNotContaining("api-key-should-not-leak")
                .hasMessageNotContaining("api-key");
    }

    @Test
    void 응답이_지연되면_타임아웃으로_예외를_던진다() throws IOException {
        CountDownLatch serverGate = new CountDownLatch(1);
        String baseUrl = startServer(exchange -> {
            try {
                serverGate.await(5, TimeUnit.SECONDS); // 테스트가 끝날 때까지 응답하지 않음(지연 흉내)
            } catch (InterruptedException ignored) {
                // test teardown 이 서버를 stop() 하면서 끊길 수 있음 — 무시
            }
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().close();
        });

        Instant start = Instant.now();
        assertThatThrownBy(() ->
                client.stream(baseUrl, "api-key", 1L, null, "질문", Duration.ofMillis(300), d -> false, cancel -> { }))
                .isInstanceOf(HermesChatClient.HermesCallException.class);
        Duration elapsed = Duration.between(start, Instant.now());

        assertThat(elapsed).isLessThan(Duration.ofSeconds(3)); // 설정한 타임아웃 근처에서 끊겼어야 함
        serverGate.countDown();
    }

    @Test
    void sink가_true를_반환하면_중단하고_interrupted를_표시한다() throws IOException {
        String baseUrl = startServer(exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write("data: {\"choices\":[{\"delta\":{\"content\":\"첫번째\"}}]}\n\n".getBytes());
                os.flush();
                try {
                    Thread.sleep(100); // 클라이언트가 취소를 처리할 시간을 준다
                } catch (InterruptedException ignored) {
                }
                os.write("data: {\"choices\":[{\"delta\":{\"content\":\"두번째\"}}]}\n\n".getBytes());
                os.flush();
                os.write("data: [DONE]\n\n".getBytes());
            } catch (IOException ignored) {
                // 클라이언트가 취소하면 쓰기 중 끊길 수 있음 — 테스트 목적상 무시
            }
        });

        List<String> received = new ArrayList<>();
        HermesChatClient.Result result = client.stream(baseUrl, "api-key", 1L, null, "질문",
                Duration.ofSeconds(5), delta -> {
                    received.add(delta);
                    return true; // 즉시 취소(클라이언트 연결 끊김 흉내)
                }, cancel -> { });

        assertThat(received).containsExactly("첫번째");
        assertThat(result.interrupted()).isTrue();
    }

    // ---- C-4 §3.3 M1: delta가 전혀 없어도 cancel 핸들로 즉시 끊는다 ----

    @Test
    void delta가_전혀_없어도_cancel_핸들을_부르면_즉시_중단된다() throws Exception {
        String baseUrl = startServer(exchange -> {
            exchange.sendResponseHeaders(200, 0);
            // 응답 바디를 절대 쓰지 않는다 — 가짜 Hermes가 delta 없이 오래 머무는 상황 재현.
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException ignored) {
                // 클라이언트가 취소(스트림 close)하면 서버 쪽 쓰기가 끊겨 여기서도 깰 수 있음 — 무시.
            }
        });

        java.util.concurrent.atomic.AtomicReference<Runnable> cancelHandle = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.ExecutorService exec = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            java.util.concurrent.Future<HermesChatClient.Result> future = exec.submit(() ->
                    client.stream(baseUrl, "api-key", 1L, null, "질문", Duration.ofSeconds(30), d -> false, cancelHandle::set));

            Instant start = Instant.now();
            // stream()은 블로킹 전에 동기적으로 cancelReceiver를 호출하므로 핸들은 거의 즉시 채워진다.
            while (cancelHandle.get() == null) {
                Thread.sleep(10);
            }
            Thread.sleep(200); // 연결이 맺어지고 응답 바디를 기다리는 상태가 될 시간을 준다.
            cancelHandle.get().run();

            HermesChatClient.Result result = future.get(3, TimeUnit.SECONDS);
            Duration elapsed = Duration.between(start, Instant.now());

            assertThat(result.interrupted()).isTrue();
            assertThat(elapsed).isLessThan(Duration.ofSeconds(3)); // 30초 타임아웃을 기다리지 않고 곧바로 끊겼어야 함
        } finally {
            exec.shutdownNow();
        }
    }
}
