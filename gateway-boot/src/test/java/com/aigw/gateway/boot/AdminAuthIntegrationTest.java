package com.aigw.gateway.boot;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import com.aigw.gateway.infra.crypto.Argon2idPasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * 管理端账号密码登录闭环集成测试（真实 Tomcat 双端口 + Filter + Cookie + CSRF）。
 * 仓储用 Mock 替代，避免测试依赖本机 PostgreSQL；Flyway 由 {@code GatewayBootSmokeTest} 之外的
 * 迁移集成测试覆盖（见 docs/版本前置验证.md）。
 */
@SpringBootTest(classes = AiGatewayApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.endpoints.web.exposure.include=health,info,prometheus",
                "management.endpoint.health.show-details=never",
                "management.endpoint.health.probes.enabled=true",
                "server.servlet.session.cookie.secure=false",
                "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"
        })
class AdminAuthIntegrationTest {

    private static final int ADMIN_PORT = freePort();
    private static final String MASTER_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String PASSWORD = "InitPass123456";

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("gateway.admin.port", () -> ADMIN_PORT);
        registry.add("gateway.crypto.master-key", () -> MASTER_KEY);
    }

    @MockitoBean
    PlatformUserRepository users;

    @MockitoBean
    com.aigw.gateway.core.port.out.AppRepository appRepository;

    @MockitoBean
    com.aigw.gateway.core.port.out.ModelConfigRepository modelConfigRepository;

    @MockitoBean
    com.aigw.gateway.core.port.out.AgentRepository agentRepository;

    @MockitoBean
    com.aigw.gateway.core.port.out.InvokeLogRepository invokeLogRepository;

    @LocalServerPort
    int businessPort;

    @Autowired
    GatewayProperties properties;

    private final Map<Long, PlatformUser> rows = new LinkedHashMap<>();
    private final AtomicLong nextId = new AtomicLong(3L);

    @BeforeEach
    void stubUsers() {
        rows.clear();
        nextId.set(3L);
        String hash = new Argon2idPasswordHasher().hash(PASSWORD);
        Instant now = Instant.now();
        rows.put(1L, new PlatformUser(1L, "admin", hash, PlatformUser.STATUS_ENABLED, now, now));
        rows.put(2L, new PlatformUser(2L, "lockuser", hash, PlatformUser.STATUS_ENABLED, now, now));
        when(users.findByUsername(anyString())).thenAnswer(invocation -> {
            String username = invocation.getArgument(0);
            return rows.values().stream().filter(u -> u.username().equals(username)).findFirst();
        });
        when(users.findById(anyLong())).thenAnswer(invocation ->
                Optional.ofNullable(rows.get(invocation.getArgument(0, Long.class))));
        when(users.findAll()).thenAnswer(invocation -> List.copyOf(rows.values()));
        when(users.existsByUsername(anyString())).thenAnswer(invocation -> {
            String username = invocation.getArgument(0);
            return rows.values().stream().anyMatch(u -> u.username().equals(username));
        });
        when(users.insert(anyString(), anyString())).thenAnswer(invocation -> {
            long id = nextId.getAndIncrement();
            String username = invocation.getArgument(0);
            String passwordHash = invocation.getArgument(1);
            rows.put(id, new PlatformUser(id, username, passwordHash, PlatformUser.STATUS_ENABLED, now, now));
            return id;
        });
        doAnswer(invocation -> {
            long id = invocation.getArgument(0, Long.class);
            String passwordHash = invocation.getArgument(1);
            PlatformUser old = rows.get(id);
            rows.put(id, new PlatformUser(old.id(), old.username(), passwordHash,
                    old.status(), old.createdAt(), old.updatedAt()));
            return null;
        }).when(users).updatePasswordHash(anyLong(), anyString());
        doAnswer(invocation -> {
            long id = invocation.getArgument(0, Long.class);
            String status = invocation.getArgument(1);
            PlatformUser old = rows.get(id);
            rows.put(id, new PlatformUser(old.id(), old.username(), old.passwordHash(),
                    status, old.createdAt(), old.updatedAt()));
            return null;
        }).when(users).updateStatus(anyLong(), anyString());
        when(users.disableUnlessLastEnabled(anyLong())).thenAnswer(invocation -> {
            long id = invocation.getArgument(0, Long.class);
            PlatformUser target = rows.get(id);
            long enabledCount = rows.values().stream().filter(PlatformUser::enabled).count();
            if (target == null || !target.enabled() || enabledCount <= 1L) {
                return false;
            }
            rows.put(id, new PlatformUser(target.id(), target.username(), target.passwordHash(),
                    "DISABLED", target.createdAt(), target.updatedAt()));
            return true;
        });
    }

    @Test
    void configurationIsBound() {
        assertThat(properties.getAdmin().getPort()).isEqualTo(ADMIN_PORT);
    }

    @Test
    void loginIssuesCookieAndSessionThenLogoutInvalidates() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> login = send(client, "POST", "/admin/auth/login",
                "{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(login.statusCode()).isEqualTo(200);
        JsonNode body = JsonSupport.readTree(login.body());
        assertThat(body.get("userId").asLong()).isEqualTo(1L);
        assertThat(body.get("username").asString()).isEqualTo("admin");
        String csrf = body.get("csrfToken").asString();
        assertThat(csrf).isNotBlank();

        String setCookie = String.join(";", login.headers().allValues("set-cookie"));
        assertThat(setCookie).contains("JSESSIONID").contains("HttpOnly").contains("SameSite=Lax");

        HttpResponse<String> session = send(client, "GET", "/admin/auth/session", null);
        assertThat(session.statusCode()).isEqualTo(200);
        JsonNode sessionBody = JsonSupport.readTree(session.body());
        assertThat(sessionBody.get("username").asString()).isEqualTo("admin");
        assertThat(sessionBody.get("csrfToken").asString()).isEqualTo(csrf);

        HttpResponse<String> logout = send(client, "POST", "/admin/auth/logout", null);
        assertThat(logout.statusCode()).isEqualTo(204);

        HttpResponse<String> afterLogout = send(client, "GET", "/admin/auth/session", null);
        assertThat(afterLogout.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(afterLogout.body()).get("code").asString()).isEqualTo("40111");
    }

    @Test
    void wrongPasswordIsUniformAndFiveFailuresLock() throws Exception {
        HttpClient client = newClient();
        String badBody = "{\"username\":\"lockuser\",\"password\":\"wrong-password\"}";
        for (int i = 0; i < 4; i++) {
            HttpResponse<String> response = send(client, "POST", "/admin/auth/login", badBody);
            assertThat(response.statusCode()).isEqualTo(401);
            JsonNode body = JsonSupport.readTree(response.body());
            assertThat(body.get("code").asString()).isEqualTo("40112");
            assertThat(body.get("message").asString()).isEqualTo("用户名或密码错误");
        }
        HttpResponse<String> fifth = send(client, "POST", "/admin/auth/login", badBody);
        assertThat(fifth.statusCode()).isEqualTo(429);
        assertThat(JsonSupport.readTree(fifth.body()).get("code").asString()).isEqualTo("40113");

        // 锁定期间即使密码正确也拒绝
        HttpResponse<String> correct = send(client, "POST", "/admin/auth/login",
                "{\"username\":\"lockuser\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(correct.statusCode()).isEqualTo(429);
        assertThat(JsonSupport.readTree(correct.body()).get("code").asString()).isEqualTo("40113");
    }

    @Test
    void writeRequestRequiresCsrfToken() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> login = send(client, "POST", "/admin/auth/login",
                "{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(login.statusCode()).isEqualTo(200);
        String csrf = JsonSupport.readTree(login.body()).get("csrfToken").asString();

        HttpResponse<String> withoutToken = send(client, "POST", "/admin/protected", "{}");
        assertThat(withoutToken.statusCode()).isEqualTo(403);
        assertThat(JsonSupport.readTree(withoutToken.body()).get("code").asString()).isEqualTo("40114");

        HttpResponse<String> withToken = sendWithCsrf(client, "POST", "/admin/protected", "{}", csrf);
        assertThat(withToken.statusCode()).isNotIn(401, 403);
    }

    @Test
    void unauthenticatedAndBusinessPortAreIsolated() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> unauth = send(client, "GET", "/admin/auth/session", null);
        assertThat(unauth.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(unauth.body()).get("code").asString()).isEqualTo("40111");

        HttpResponse<String> business = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + businessPort + "/admin/auth/session"))
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(business.statusCode()).isEqualTo(404);
    }

    @Test
    void changePasswordRotatesCredentialThroughHttp() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> login = send(client, "POST", "/admin/auth/login",
                "{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(login.statusCode()).isEqualTo(200);
        String csrf = JsonSupport.readTree(login.body()).get("csrfToken").asString();

        HttpResponse<String> wrongOld = sendWithCsrf(client, "POST", "/admin/auth/change-password",
                "{\"oldPassword\":\"wrong\",\"newPassword\":\"NewPassword123456\"}", csrf);
        assertThat(wrongOld.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(wrongOld.body()).get("code").asString()).isEqualTo("40115");

        HttpResponse<String> ok = sendWithCsrf(client, "POST", "/admin/auth/change-password",
                "{\"oldPassword\":\"" + PASSWORD + "\",\"newPassword\":\"NewPassword123456\"}", csrf);
        assertThat(ok.statusCode()).isEqualTo(204);
        assertThat(rows.get(1L).passwordHash()).isNotEqualTo(rows.get(2L).passwordHash());
    }

    @Test
    void userManagementLifecycleThroughHttp() throws Exception {
        HttpClient client = newClient();
        HttpResponse<String> login = send(client, "POST", "/admin/auth/login",
                "{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}");
        String csrf = JsonSupport.readTree(login.body()).get("csrfToken").asString();

        HttpResponse<String> list = send(client, "GET", "/admin/users", null);
        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.body()).doesNotContain("passwordHash");
        JsonNode listBody = JsonSupport.readTree(list.body());
        assertThat(listBody.get("total").asInt()).isEqualTo(2);
        assertThat(listBody.get("page").asInt()).isEqualTo(0);
        assertThat(listBody.get("size").asInt()).isEqualTo(20);

        HttpResponse<String> paged = send(client, "GET", "/admin/users?page=1&size=1", null);
        assertThat(paged.statusCode()).isEqualTo(200);
        JsonNode pagedBody = JsonSupport.readTree(paged.body());
        assertThat(pagedBody.get("items").size()).isEqualTo(1);
        assertThat(pagedBody.get("page").asInt()).isEqualTo(1);
        assertThat(pagedBody.get("size").asInt()).isEqualTo(1);

        HttpResponse<String> noCsrf = send(client, "POST", "/admin/users",
                "{\"username\":\"third\",\"password\":\"ThirdPassword123\"}");
        assertThat(noCsrf.statusCode()).isEqualTo(403);
        assertThat(JsonSupport.readTree(noCsrf.body()).get("code").asString()).isEqualTo("40114");

        HttpResponse<String> created = sendWithCsrf(client, "POST", "/admin/users",
                "{\"username\":\"third\",\"password\":\"ThirdPassword123\"}", csrf);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(JsonSupport.readTree(created.body()).get("username").asString()).isEqualTo("third");
        assertThat(created.body()).doesNotContain("passwordHash");

        HttpResponse<String> duplicate = sendWithCsrf(client, "POST", "/admin/users",
                "{\"username\":\"third\",\"password\":\"ThirdPassword123\"}", csrf);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(JsonSupport.readTree(duplicate.body()).get("code").asString()).isEqualTo("40907");

        HttpResponse<String> disabled = sendWithCsrf(client, "PATCH", "/admin/users/2",
                "{\"status\":\"DISABLED\"}", csrf);
        assertThat(disabled.statusCode()).isEqualTo(200);
        assertThat(rows.get(2L).enabled()).isFalse();
    }

    private HttpClient newClient() {
        CookieManager cookies = new CookieManager();
        cookies.setCookiePolicy(CookiePolicy.ACCEPT_ALL);
        return HttpClient.newBuilder().cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(5)).build();
    }

    private HttpResponse<String> send(HttpClient client, String method, String path, String jsonBody)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + ADMIN_PORT + path))
                .timeout(Duration.ofSeconds(10));
        if (jsonBody == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> sendWithCsrf(HttpClient client, String method, String path,
                                               String jsonBody, String csrf)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + ADMIN_PORT + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-CSRF-Token", csrf)
                .method(method, HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
