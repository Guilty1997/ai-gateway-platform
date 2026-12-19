package com.aigw.gateway.boot;

import com.aigw.gateway.core.model.AgentConfig;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.port.out.AgentRepository;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.InvokeLogRepository;
import com.aigw.gateway.core.port.out.ModelConfigRepository;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import com.aigw.gateway.infra.crypto.AesGcmCryptoService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * P1 非流式 API 契约测试（冻结 {code,message,requestId} 与请求/响应结构，后续只增不改）。
 * 用本地 mock OpenAI 端点 + 真实 Filter 链 + mock 仓储，验证签名/nonce/错误码/成功响应。
 */
@SpringBootTest(classes = AiGatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.endpoints.web.exposure.include=health,info,prometheus",
                "management.endpoint.health.show-details=never",
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
                "server.servlet.session.cookie.secure=false"
        })
class ChatContractTest {

    private static final String APP_ID = "app_test001";
    private static final String USER_ID = "user-001";
    private static final String SECRET = "contract-test-secret-12345";
    private static final String MASTER_KEY = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final String ENC_SECRET = new AesGcmCryptoService(MASTER_KEY)
            .encrypt(SECRET, "app.secret_enc");
    private static final String ENC_API_KEY = new AesGcmCryptoService(MASTER_KEY)
            .encrypt("sk-mock", "model_config.api_key_enc");

    private static HttpServer mockOpenAi;
    private static final AtomicReference<String> lastModelRequest = new AtomicReference<>("");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("gateway.admin.port", () -> 18082);
        registry.add("gateway.crypto.master-key", () -> MASTER_KEY);
    }

    @BeforeAll
    static void startMock() throws Exception {
        mockOpenAi = HttpServer.create(new InetSocketAddress("127.0.0.1", 18083), 0);
        mockOpenAi.createContext("/", exchange -> {
            byte[] reqBytes = exchange.getRequestBody().readAllBytes();
            lastModelRequest.set(new String(reqBytes, StandardCharsets.UTF_8));
            String json = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-test",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"契约测试回复"},"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":9,"completion_tokens":4,"total_tokens":13}}
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
            exchange.close();
        });
        mockOpenAi.start();
    }

    @AfterAll
    static void stopMock() {
        mockOpenAi.stop(0);
    }

    @MockitoBean PlatformUserRepository platformUserRepository;
    @MockitoBean AppRepository appRepository;
    @MockitoBean AgentRepository agentRepository;
    @MockitoBean ModelConfigRepository modelConfigRepository;
    @MockitoBean InvokeLogRepository invokeLogRepository;

    @LocalServerPort int businessPort;

    @BeforeEach
    void stubRepositories() {
        lastModelRequest.set("");
        when(appRepository.findByAppId(APP_ID)).thenReturn(Optional.of(new AppRecord(
                APP_ID, ENC_SECRET, "契约测试应用", "ENABLED", List.of(), List.of(), false)));
        when(appRepository.findByAppId("app_notexist")).thenReturn(Optional.empty());
        when(agentRepository.findById(anyLong())).thenReturn(Optional.of(new AgentConfig(
                1L, "agent", "sys", 1L, List.of(), false, "ENABLED", 5, 20, 8192)));
        when(agentRepository.isAuthorized(anyString(), anyLong())).thenReturn(true);
        when(modelConfigRepository.findById(anyLong())).thenReturn(Optional.of(new ModelConfigRecord(
                1L, "openai", "http://127.0.0.1:18083/v1", ENC_API_KEY, "gpt-test",
                true, 10_000L, 3_000L, 128_000, 4_096, false)));
    }

    @Test
    void successResponseFrozenContract() throws Exception {
        String body = "{\"agentId\":\"1\",\"message\":\"hello\",\"stream\":false}";
        CallResult response = signedCall(APP_ID, USER_ID, SECRET, body, "contract-nonce-000001");
        assertEquals(200, response.status());
        String json = response.body();
        assertNotNull(json);
        assertTrue(json.contains("\"content\":\"契约测试回复\""));
        assertTrue(json.contains("\"finishReason\":\"STOP\""));
        assertTrue(json.contains("\"tokenIn\":9"));
        assertTrue(json.contains("\"tokenOut\":4"));
        assertTrue(json.contains("\"estimated\":false"));
        assertTrue(json.contains("\"requestId\":\"req_"));
        assertTrue(json.contains("\"invocationId\":\"inv_"));
        assertTrue(json.contains("\"conversationId\":null"));
        assertTrue(json.contains("\"userMessageId\":null"));
        assertTrue(json.contains("\"assistantMessageId\":null"));
        // M1：Agent 的 systemPrompt 必须实际下发到模型入参
        String modelRequest = lastModelRequest.get();
        assertTrue(modelRequest.contains("\"role\":\"system\""));
        assertTrue(modelRequest.contains("\"sys\""));
    }

    @Test
    void badSignatureReturnsUniformError() throws Exception {
        String body = "{\"agentId\":\"1\",\"message\":\"hello\",\"stream\":false}";
        CallResult response = signedCall(APP_ID, USER_ID, "wrong-secret", body, "contract-nonce-000002");
        assertEquals(401, response.status());
        assertEquals("{\"code\":\"40102\",\"message\":\"签名错误\",\"requestId\":null}", response.body());
    }

    @Test
    void replayedNonceReturnsUniformError() throws Exception {
        String body = "{\"agentId\":\"1\",\"message\":\"hello\",\"stream\":false}";
        String nonce = "contract-nonce-000003";
        CallResult first = signedCall(APP_ID, USER_ID, SECRET, body, nonce);
        assertEquals(200, first.status());
        CallResult second = signedCall(APP_ID, USER_ID, SECRET, body, nonce);
        assertEquals(401, second.status());
        assertEquals("{\"code\":\"40104\",\"message\":\"nonce 重复\",\"requestId\":null}", second.body());
    }

    @Test
    void unknownAppReturnsUniformError() throws Exception {
        String body = "{\"agentId\":\"1\",\"message\":\"hello\",\"stream\":false}";
        CallResult response = signedCall("app_notexist", USER_ID, "any", body, "contract-nonce-000004");
        assertEquals(401, response.status());
        assertEquals("{\"code\":\"40101\",\"message\":\"应用不存在或已禁用\",\"requestId\":null}",
                response.body());
    }

    @Test
    void invalidJsonBodyReturnsUniformBadRequest() throws Exception {
        CallResult response = signedCall(APP_ID, USER_ID, SECRET, "{\"agentId\":\"1\",",
                "contract-nonce-000005");
        assertEquals(400, response.status());
        assertEquals("{\"code\":\"40001\",\"message\":\"请求体 JSON 非法\",\"requestId\":null}",
                response.body());
    }

    private CallResult signedCall(String appId, String userId, String secret,
                                  String body, String nonce) throws Exception {
        byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(System.currentTimeMillis());
        String canonical = String.join("\n", "POST", "/api/ai/chat", appId, userId, ts, nonce,
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bodyBytes)));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getEncoder().encodeToString(
                mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + businessPort + "/api/ai/chat"))
                .header("Content-Type", "application/json")
                .header("X-App-Id", appId)
                .header("X-User-Id", userId)
                .header("X-Timestamp", ts)
                .header("X-Nonce", nonce)
                .header("X-Signature", signature)
                .POST(HttpRequest.BodyPublishers.ofByteArray(bodyBytes))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new CallResult(response.statusCode(), response.body());
    }

    private record CallResult(int status, String body) {
    }
}
