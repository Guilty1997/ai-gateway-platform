package com.aigw.gateway.boot.verification;

import com.aigw.gateway.core.client.ClientLease;
import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.model.ChatMessage;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.model.ModelRequest;
import com.aigw.gateway.core.model.ModelTurnResult;
import com.aigw.gateway.model.springai.SpringAiClientFactory;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.core.Timeout;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.boot.SpringBootVersion;
import org.springframework.core.SpringVersion;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P0-0 技术验证：Spring AI 2.1.0 底层 ChatModel 流式 + tools schema + 原生 tool_calls（不自动执行）
 * + stream_options.include_usage + 连接/读取超时 + Jackson 3。
 */
class SpringAiCapabilityTest {

    @Test
    void versionsAndJackson3() {
        assertEquals("4.2.0", SpringBootVersion.getVersion());
        assertEquals("7.1.0", SpringVersion.getVersion());
        assertEquals("2.1.0", OpenAiChatModel.class.getPackage().getImplementationVersion());
        assertEquals("tools.jackson.databind", ObjectMapper.class.getPackage().getName());
        assertEquals("3.1.8", ObjectMapper.class.getPackage().getImplementationVersion());
        assertTrue(classExists("com.fasterxml.jackson.databind.ObjectMapper"), "Jackson 2 is transitively present via OpenAI SDK");
        // 业务代码统一 Jackson 3
        assertEquals("{\"n\":1}", new ObjectMapper().writeValueAsString(java.util.Map.of("n", 1)));
    }

    @Test
    void streamWithToolSchemaReturnsNativeToolCallsWithoutExecutingCallbacks() throws Exception {
        List<String> requestBodies = new CopyOnWriteArrayList<>();
        AtomicInteger callbackCalls = new AtomicInteger();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requestBodies.add(body);
            String sse = """
                    data: {"id":"chatcmpl-1","object":"chat.completion.chunk","created":1734500000,"model":"gpt-test","choices":[{"index":0,"delta":{"role":"assistant","content":"你好"},"finish_reason":null}]}

                    data: {"id":"chatcmpl-1","object":"chat.completion.chunk","created":1734500000,"model":"gpt-test","choices":[{"index":0,"delta":{"content":"，世界"},"finish_reason":null}]}

                    data: {"id":"chatcmpl-1","object":"chat.completion.chunk","created":1734500000,"model":"gpt-test","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"get_weather","arguments":"{\\"city\\":"}}]},"finish_reason":null}]}

                    data: {"id":"chatcmpl-1","object":"chat.completion.chunk","created":1734500000,"model":"gpt-test","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\\"北京\\"}"}}]},"finish_reason":null}]}

                    data: {"id":"chatcmpl-1","object":"chat.completion.chunk","created":1734500000,"model":"gpt-test","choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}

                    data: {"id":"chatcmpl-1","object":"chat.completion.chunk","created":1734500000,"model":"gpt-test","choices":[],"usage":{"prompt_tokens":11,"completion_tokens":7,"total_tokens":18}}

                    data: [DONE]

                    """;
            byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
            exchange.close();
        });
        server.start();
        try {
            OpenAiChatModel model = model(server, Duration.ofSeconds(5), Duration.ofSeconds(10));
            ToolCallback placeholder = new ToolCallback() {
                @Override
                public ToolDefinition getToolDefinition() {
                    return ToolDefinition.builder()
                            .name("get_weather")
                            .description("查询城市天气")
                            .inputSchema("{\"type\":\"object\",\"properties\":{\"city\":{\"type\":\"string\"}},\"required\":[\"city\"]}")
                            .build();
                }

                @Override
                public String call(String toolInput) {
                    callbackCalls.incrementAndGet();
                    throw new AssertionError("placeholder callback must not be executed by ChatModel.stream");
                }
            };
            OpenAiChatOptions options = OpenAiChatOptions.builder()
                    .model("gpt-test")
                    .maxCompletionTokens(256)
                    .streamUsage(true)
                    .toolCallbacks(List.of(placeholder))
                    .build();
            Prompt prompt = new Prompt(List.of(new UserMessage("北京天气?")), options);
            Flux<ChatResponse> flux = model.stream(prompt);
            List<ChatResponse> responses = flux.collectList().block(Duration.ofSeconds(10));
            assertNotNull(responses);

            assertEquals(0, callbackCalls.get());
            String body = requestBodies.get(0);
            assertTrue(body.contains("\"tools\""), "tool definitions should be sent");
            assertTrue(body.contains("get_weather"));
            assertTrue(body.contains("\"stream_options\":{") && body.contains("\"include_usage\":true"));
            assertTrue(body.contains("\"max_completion_tokens\":256"));
            assertTrue(body.contains("\"stream\":true"));

            ChatResponse last = responses.get(responses.size() - 1);
            assertEquals(1, last.getResult().getOutput().getToolCalls().size());
            var toolCall = last.getResult().getOutput().getToolCalls().get(0);
            assertEquals("call_1", toolCall.id());
            assertEquals("get_weather", toolCall.name());
            assertEquals("{\"city\":\"北京\"}", toolCall.arguments());
            assertEquals("TOOL_CALLS", last.getResult().getMetadata().getFinishReason());
            assertEquals(11, last.getMetadata().getUsage().getPromptTokens());
            assertEquals(7, last.getMetadata().getUsage().getCompletionTokens());
            assertFalse(responses.get(0).getResult().getOutput().getText().isEmpty());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void readTimeoutIsEnforcedByHttpClient() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            try {
                byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (IOException ignored) {
            }
            exchange.close();
        });
        server.start();
        try {
            OpenAiChatModel model = model(server, Duration.ofMillis(300), Duration.ofMillis(800));
            OpenAiChatOptions options = OpenAiChatOptions.builder().model("m").build();
            long start = System.nanoTime();
            Throwable thrown = null;
            try {
                model.call(new Prompt(List.of(new UserMessage("hi")), options));
            } catch (Throwable t) {
                thrown = t;
            }
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            assertNotNull(thrown, "call should time out");
            assertTrue(elapsedMs < 2500, "read/request timeout should cut 3s delay short, elapsed=" + elapsedMs);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void platformAdapterCompletesNonStreamViaMockOpenAi() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String json = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-test",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"适配器可用"},"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":4,"completion_tokens":2,"total_tokens":6}}
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            ModelConfigSnapshot cfg = new ModelConfigSnapshot(1L, "openai", baseUrl, "sk-test", "gpt-test",
                    5_000L, 2_000L, 128_000, 4_096, "v1");
            ModelClient client = new SpringAiClientFactory().create(cfg);
            ModelRequest request = new ModelRequest("gpt-test", List.of(ChatMessage.user("hi")), List.of(), 256, 5_000, true);
            ModelTurnResult result = client.complete(request, new ClientLease() {
                @Override public String clientKey() { return "test"; }
                @Override public void close() { }
            });
            assertEquals("适配器可用", result.content());
            assertNotNull(result.usage());
            assertEquals(4, result.usage().promptTokens());
        } finally {
            server.stop(0);
        }
    }

    private static OpenAiChatModel model(HttpServer server, Duration readTimeout, Duration requestTimeout) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        Timeout timeout = Timeout.builder()
                .connect(Duration.ofMillis(500))
                .read(readTimeout)
                .write(Duration.ofMillis(500))
                .request(requestTimeout)
                .build();
        SpringAiOpenAiHttpClient httpClient = SpringAiOpenAiHttpClient.builder().timeout(timeout).build();
        ClientOptions clientOptions = ClientOptions.builder()
                .baseUrl(baseUrl)
                .apiKey("test-key")
                .timeout(timeout)
                .maxRetries(0)
                .httpClient(httpClient)
                .build();
        OpenAIClient client = new OpenAIClientImpl(clientOptions);
        OpenAiChatOptions defaults = OpenAiChatOptions.builder().model("gpt-test").build();
        return OpenAiChatModel.builder()
                .openAiClient(client)
                .openAiClientAsync(client.async())
                .options(defaults)
                .build();
    }

    private static boolean classExists(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
