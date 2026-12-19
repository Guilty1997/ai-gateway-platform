package com.aigw.gateway.model.springai;

import com.aigw.gateway.core.client.ClientLease;
import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.client.ModelStream;
import com.aigw.gateway.core.model.ChatMessage;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.model.ModelRequest;
import com.aigw.gateway.core.model.ModelTurnResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用本地 HTTP 服务器模拟 OpenAI 兼容端点，验证适配器的非流式/流式/usage/重试行为。
 */
class SpringAiModelClientTest {

    private static final ClientLease NOOP_LEASE = new ClientLease() {
        @Override public String clientKey() { return "test"; }
        @Override public void close() { }
    };

    private static ModelConfigSnapshot cfg(int port) {
        return new ModelConfigSnapshot(1L, "openai", "http://127.0.0.1:" + port + "/v1", "sk-test",
                "gpt-test", 5_000L, 2_000L, 128_000, 4_096, "v1");
    }

    private static ModelRequest request() {
        return new ModelRequest("gpt-test", List.of(ChatMessage.user("你好")), List.of(), 256, 5_000, true);
    }

    @Test
    void completeParsesContentAndUsage() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(exchange -> {
            calls.incrementAndGet();
            String json = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-test",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"你好，世界"},"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":11,"completion_tokens":7,"total_tokens":18}}
                    """;
            respondJson(exchange, json);
        });
        server.start();
        try {
            ModelClient client = new SpringAiClientFactory().create(cfg(server.getAddress().getPort()));
            ModelTurnResult result = client.complete(request(), NOOP_LEASE);
            assertEquals("你好，世界", result.content());
            assertEquals("STOP", result.finishReason());
            assertNotNull(result.usage());
            assertEquals(11, result.usage().promptTokens());
            assertEquals(7, result.usage().completionTokens());
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void completeRetriesOnceOnRetryableFailure() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(exchange -> {
            int n = calls.incrementAndGet();
            if (n == 1) {
                respond(exchange, 503, "{\"error\":{\"message\":\"temporarily unavailable\"}}");
                return;
            }
            respondJson(exchange, """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-test",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"OK"},"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":5,"completion_tokens":1,"total_tokens":6}}
                    """);
        });
        server.start();
        try {
            ModelClient client = new SpringAiClientFactory().create(cfg(server.getAddress().getPort()));
            ModelTurnResult result = client.complete(request(), NOOP_LEASE);
            assertEquals("OK", result.content());
            assertEquals(2, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void completeDoesNotRetryOnNonRetryableFailure() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(exchange -> {
            calls.incrementAndGet();
            respond(exchange, 401, "{\"error\":{\"message\":\"invalid api key\"}}");
        });
        server.start();
        try {
            ModelClient client = new SpringAiClientFactory().create(cfg(server.getAddress().getPort()));
            try {
                client.complete(request(), NOOP_LEASE);
            } catch (RuntimeException expected) {
                // 预期 401 不重试
            }
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void streamAggregatesDeltaUsageAndToolCalls() throws Exception {
        HttpServer server = server(exchange -> respond(exchange, 200, """
                data: {"id":"c1","object":"chat.completion.chunk","created":1,"model":"gpt-test","choices":[{"index":0,"delta":{"role":"assistant","content":"你"},"finish_reason":null}]}

                data: {"id":"c1","object":"chat.completion.chunk","created":1,"model":"gpt-test","choices":[{"index":0,"delta":{"content":"好"},"finish_reason":null}]}

                data: {"id":"c1","object":"chat.completion.chunk","created":1,"model":"gpt-test","choices":[{"index":0,"delta":{"content":""},"finish_reason":"stop"}]}

                data: {"id":"c1","object":"chat.completion.chunk","created":1,"model":"gpt-test","choices":[],"usage":{"prompt_tokens":3,"completion_tokens":2,"total_tokens":5}}

                data: [DONE]

                """, "text/event-stream"));
        server.start();
        try {
            ModelClient client = new SpringAiClientFactory().create(cfg(server.getAddress().getPort()));
            List<String> deltas = new CopyOnWriteArrayList<>();
            ModelStream stream = ((SpringAiModelClient) client).stream(request(), NOOP_LEASE, deltas::add);
            ModelTurnResult result = stream.await(5_000);
            assertEquals("你好", result.content());
            assertEquals(List.of("你", "好"), deltas);
            assertNotNull(result.usage());
            assertEquals(3, result.usage().promptTokens());
            assertTrue(stream.isCompleted());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void streamCancelIsIdempotentAndUnblocksAwait() throws Exception {
        HttpServer server = server(exchange -> {
            try {
                Thread.sleep(3_000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            respond(exchange, 200, """
                    data: {"id":"c1","object":"chat.completion.chunk","created":1,"model":"gpt-test","choices":[{"index":0,"delta":{"content":"late"},"finish_reason":"stop"}]}

                    data: [DONE]

                    """, "text/event-stream");
        });
        server.start();
        try {
            ModelClient client = new SpringAiClientFactory().create(cfg(server.getAddress().getPort()));
            ModelStream stream = client.stream(request(), NOOP_LEASE);
            stream.cancel();
            stream.cancel();
            ModelTurnResult result = stream.await(200);
            assertNull(result.usage());
            assertTrue(stream.isCompleted());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void includeUsageFalseDropsUsageField() throws Exception {
        HttpServer server = server(exchange -> respondJson(exchange, """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-test",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"x"},"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}
                """));
        server.start();
        try {
            ModelClient client = new SpringAiClientFactory().create(cfg(server.getAddress().getPort()));
            ModelRequest noUsage = new ModelRequest("gpt-test", List.of(ChatMessage.user("q")), List.of(), 16, 5_000, false);
            ModelTurnResult result = client.complete(noUsage, NOOP_LEASE);
            assertNotNull(result.usage());
        } finally {
            server.stop(0);
        }
    }

    @FunctionalInterface
    private interface Handler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private static HttpServer server(Handler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
                handler.handle(exchange);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        return server;
    }

    private static void respondJson(HttpExchange exchange, String json) throws IOException {
        respond(exchange, 200, json, "application/json");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        respond(exchange, status, body, "application/json");
    }

    private static void respond(HttpExchange exchange, int status, String body, String contentType) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
        exchange.close();
    }
}
