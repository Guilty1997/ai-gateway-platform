package com.aigw.gateway.boot;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.AdminAuditEntry;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.out.AdminAuditRepository;
import com.aigw.gateway.core.port.out.AppUserRepository;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import com.aigw.gateway.core.port.out.SsoTicketRepository;
import com.aigw.gateway.infra.crypto.AesGcmCryptoService;
import com.aigw.gateway.infra.crypto.Argon2idPasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端账号密码登录闭环集成测试（真实 Tomcat 双端口 + Filter + Cookie + CSRF）。
 * 仓储用 Mock 替代，避免测试依赖本机 PostgreSQL；
 * 数据库迁移由连接真实数据库的测试单独覆盖。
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
    private static final String SSO_SECRET = "sso-test-secret-123456";
    private static final String ENC_SSO_SECRET = new AesGcmCryptoService(MASTER_KEY)
            .encrypt(SSO_SECRET, "app.secret_enc");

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

    @MockitoBean
    AppUserRepository appUserRepository;

    @MockitoBean
    SsoTicketRepository ssoTicketRepository;

    @MockitoBean
    AdminAuditRepository adminAuditRepository;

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
        rows.put(1L, new PlatformUser(1L, "admin", hash, PlatformUserRole.ADMIN,
                PlatformUser.STATUS_ENABLED, null, now, now));
        rows.put(2L, new PlatformUser(2L, "lockuser", hash, PlatformUserRole.ADMIN,
                PlatformUser.STATUS_ENABLED, null, now, now));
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
        when(users.insert(anyString(), anyString(), any(PlatformUserRole.class))).thenAnswer(invocation -> {
            long id = nextId.getAndIncrement();
            String username = invocation.getArgument(0);
            String passwordHash = invocation.getArgument(1);
            PlatformUserRole role = invocation.getArgument(2);
            rows.put(id, new PlatformUser(id, username, passwordHash, role,
                    PlatformUser.STATUS_ENABLED, null, now, now));
            return id;
        });
        doAnswer(invocation -> {
            long id = invocation.getArgument(0, Long.class);
            String passwordHash = invocation.getArgument(1);
            Instant passwordChangedAt = invocation.getArgument(2);
            PlatformUser old = rows.get(id);
            rows.put(id, new PlatformUser(old.id(), old.username(), passwordHash, old.role(),
                    old.status(), passwordChangedAt, old.createdAt(), old.updatedAt()));
            return null;
        }).when(users).updatePasswordHash(anyLong(), anyString(), any(Instant.class));
        doAnswer(invocation -> {
            long id = invocation.getArgument(0, Long.class);
            String status = invocation.getArgument(1);
            PlatformUser old = rows.get(id);
            rows.put(id, new PlatformUser(old.id(), old.username(), old.passwordHash(), old.role(),
                    status, old.passwordChangedAt(), old.createdAt(), old.updatedAt()));
            return null;
        }).when(users).updateStatus(anyLong(), anyString());
        when(users.disableUnlessLastEnabled(anyLong())).thenAnswer(invocation -> {
            long id = invocation.getArgument(0, Long.class);
            PlatformUser target = rows.get(id);
            long enabledAdmins = rows.values().stream().filter(PlatformUser::enabledAdmin).count();
            if (target == null || !target.enabled()
                    || (target.enabledAdmin() && enabledAdmins <= 1L)) {
                return false;
            }
            rows.put(id, new PlatformUser(target.id(), target.username(), target.passwordHash(), target.role(),
                    "DISABLED", target.passwordChangedAt(), target.createdAt(), target.updatedAt()));
            return true;
        });
        when(users.updateRoleAndStatusUnlessLastEnabledAdmin(anyLong(), any(PlatformUserRole.class), anyString()))
                .thenAnswer(invocation -> {
                    long id = invocation.getArgument(0, Long.class);
                    PlatformUserRole role = invocation.getArgument(1);
                    String status = invocation.getArgument(2);
                    PlatformUser target = rows.get(id);
                    if (target == null) {
                        return false;
                    }
                    long enabledAdmins = rows.values().stream().filter(PlatformUser::enabledAdmin).count();
                    boolean removesEnabledAdmin = target.enabledAdmin()
                            && (role != PlatformUserRole.ADMIN || !PlatformUser.STATUS_ENABLED.equals(status));
                    if (removesEnabledAdmin && enabledAdmins <= 1L) {
                        return false;
                    }
                    rows.put(id, new PlatformUser(target.id(), target.username(), target.passwordHash(), role,
                            status, target.passwordChangedAt(), target.createdAt(), target.updatedAt()));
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
        assertThat(body.get("role").asString()).isEqualTo("ADMIN");
        String csrf = body.get("csrfToken").asString();
        assertThat(csrf).isNotBlank();

        String setCookie = String.join(";", login.headers().allValues("set-cookie"));
        assertThat(setCookie).contains("JSESSIONID").contains("HttpOnly").contains("SameSite=Lax");

        HttpResponse<String> session = send(client, "GET", "/admin/auth/session", null);
        assertThat(session.statusCode()).isEqualTo(200);
        JsonNode sessionBody = JsonSupport.readTree(session.body());
        assertThat(sessionBody.get("username").asString()).isEqualTo("admin");
        assertThat(sessionBody.get("role").asString()).isEqualTo("ADMIN");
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
        assertThat(rows.get(1L).passwordChangedAt()).isNotNull();
        ArgumentCaptor<AdminAuditEntry> auditCaptor = ArgumentCaptor.forClass(AdminAuditEntry.class);
        verify(adminAuditRepository).insert(auditCaptor.capture());
        assertThat(auditCaptor.getValue().afterSummary())
                .doesNotContain(PASSWORD)
                .doesNotContain("NewPassword123456")
                .doesNotContain("passwordHash");

        HttpResponse<String> stale = send(client, "GET", "/admin/auth/session", null);
        assertThat(stale.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(stale.body()).get("code").asString()).isEqualTo("40111");
    }

    @Test
    void resetPasswordAndDisableInvalidateTargetAdminSession() throws Exception {
        String targetUsername = "session-target";
        String targetHash = new Argon2idPasswordHasher().hash(PASSWORD);
        Instant now = Instant.now();
        rows.put(4L, new PlatformUser(4L, targetUsername, targetHash, PlatformUserRole.ADMIN,
                PlatformUser.STATUS_ENABLED, null, now, now));
        HttpClient adminClient = newClient();
        HttpClient targetClient = newClient();
        HttpResponse<String> adminLogin = send(adminClient, "POST", "/admin/auth/login",
                "{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}");
        String adminCsrf = JsonSupport.readTree(adminLogin.body()).get("csrfToken").asString();
        HttpResponse<String> targetLogin = send(targetClient, "POST", "/admin/auth/login",
                "{\"username\":\"" + targetUsername + "\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(targetLogin.statusCode()).isEqualTo(200);

        String newPassword = "ResetPassword123456";
        HttpResponse<String> reset = sendWithCsrf(adminClient, "POST", "/admin/users/4/reset-password",
                "{\"newPassword\":\"" + newPassword + "\"}", adminCsrf);
        assertThat(reset.statusCode()).isEqualTo(204);
        HttpResponse<String> invalidAfterReset = send(targetClient, "GET", "/admin/auth/session", null);
        assertThat(invalidAfterReset.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(invalidAfterReset.body()).get("code").asString()).isEqualTo("40111");

        HttpResponse<String> relogin = send(targetClient, "POST", "/admin/auth/login",
                "{\"username\":\"" + targetUsername + "\",\"password\":\"" + newPassword + "\"}");
        assertThat(relogin.statusCode()).isEqualTo(200);
        HttpResponse<String> disable = sendWithCsrf(adminClient, "PATCH", "/admin/users/4",
                "{\"status\":\"DISABLED\"}", adminCsrf);
        assertThat(disable.statusCode()).isEqualTo(200);
        HttpResponse<String> invalidAfterDisable = send(targetClient, "GET", "/admin/auth/session", null);
        assertThat(invalidAfterDisable.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(invalidAfterDisable.body()).get("code").asString()).isEqualTo("40111");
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
                "{\"username\":\"third\",\"password\":\"ThirdPassword123\",\"role\":\"USER\"}");
        assertThat(noCsrf.statusCode()).isEqualTo(403);
        assertThat(JsonSupport.readTree(noCsrf.body()).get("code").asString()).isEqualTo("40114");

        HttpResponse<String> created = sendWithCsrf(client, "POST", "/admin/users",
                "{\"username\":\"third\",\"password\":\"ThirdPassword123\",\"role\":\"USER\"}", csrf);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(JsonSupport.readTree(created.body()).get("username").asString()).isEqualTo("third");
        assertThat(JsonSupport.readTree(created.body()).get("role").asString()).isEqualTo("USER");
        assertThat(created.body()).doesNotContain("passwordHash");

        HttpResponse<String> duplicate = sendWithCsrf(client, "POST", "/admin/users",
                "{\"username\":\"third\",\"password\":\"ThirdPassword123\",\"role\":\"USER\"}", csrf);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(JsonSupport.readTree(duplicate.body()).get("code").asString()).isEqualTo("40907");

        HttpResponse<String> disabled = sendWithCsrf(client, "PATCH", "/admin/users/2",
                "{\"status\":\"DISABLED\"}", csrf);
        assertThat(disabled.statusCode()).isEqualTo(200);
        assertThat(rows.get(2L).enabled()).isFalse();

        HttpResponse<String> selfDisable = sendWithCsrf(client, "PATCH", "/admin/users/1",
                "{\"status\":\"DISABLED\"}", csrf);
        assertThat(selfDisable.statusCode()).isEqualTo(400);
        assertThat(JsonSupport.readTree(selfDisable.body()).get("code").asString()).isEqualTo("40001");

        HttpResponse<String> lastAdmin = sendWithCsrf(client, "PATCH", "/admin/users/1",
                "{\"role\":\"USER\"}", csrf);
        assertThat(lastAdmin.statusCode()).isEqualTo(409);
        assertThat(JsonSupport.readTree(lastAdmin.body()).get("code").asString()).isEqualTo("40908");

        HttpResponse<String> missing = sendWithCsrf(client, "PATCH", "/admin/users/999",
                "{\"status\":\"DISABLED\"}", csrf);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(JsonSupport.readTree(missing.body()).get("code").asString()).isEqualTo("40403");

        HttpResponse<String> reset = sendWithCsrf(client, "POST", "/admin/users/3/reset-password",
                "{\"newPassword\":\"ResetPassword123456\"}", csrf);
        assertThat(reset.statusCode()).isEqualTo(204);
        assertThat(rows.get(3L).passwordChangedAt()).isNotNull();

        HttpResponse<String> filtered = send(client, "GET", "/admin/users?role=USER&status=ENABLED&keyword=thi", null);
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(JsonSupport.readTree(filtered.body()).get("total").asInt()).isEqualTo(1);
    }

    @Test
    void appUserManagementAndUserAuthModeThroughHttp() throws Exception {
        AtomicReference<AppRecord> appRef = new AtomicReference<>(new AppRecord(
                "app_1", "enc", "demo", "ENABLED", List.of(), List.of(), "ENFORCED", false));
        when(appRepository.findByAppId("app_1")).thenAnswer(invocation -> Optional.of(appRef.get()));
        when(appUserRepository.countByApp("app_1", null, null)).thenReturn(1L);
        when(appUserRepository.findByApp("app_1", null, null, 0, 20)).thenReturn(List.of(
                new AppUser(1L, "app_1", "user-1", "Alice", "ENABLED", null, Instant.now(), Instant.now())));
        when(appUserRepository.findByAppIdAndOpenId("app_1", "user-1")).thenReturn(Optional.of(
                new AppUser(1L, "app_1", "user-1", "Alice", "ENABLED", null, Instant.now(), Instant.now())));
        when(appUserRepository.upsert(eq("app_1"), any(AppUserUpsert.class))).thenReturn(
                new AppUser(1L, "app_1", "user-1", "Alice Updated", "DISABLED", null,
                        Instant.now(), Instant.now()));
        doAnswer(invocation -> {
            AppRecord old = appRef.get();
            appRef.set(new AppRecord(old.appId(), old.secretEnc(), old.name(), old.status(),
                    old.ipWhitelist(), old.redirectUris(), invocation.getArgument(1), old.deleted()));
            return null;
        }).when(appRepository).updateUserAuthMode(eq("app_1"), anyString());

        HttpClient client = newClient();
        HttpResponse<String> login = send(client, "POST", "/admin/auth/login",
                "{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}");
        String csrf = JsonSupport.readTree(login.body()).get("csrfToken").asString();

        HttpResponse<String> list = send(client, "GET", "/admin/apps/app_1/users", null);
        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(JsonSupport.readTree(list.body()).get("total").asInt()).isEqualTo(1);

        HttpResponse<String> upsert = sendWithCsrf(client, "PUT", "/admin/apps/app_1/users/user-1",
                "{\"displayName\":\"Alice Updated\",\"status\":\"DISABLED\"}", csrf);
        assertThat(upsert.statusCode()).isEqualTo(200);
        assertThat(JsonSupport.readTree(upsert.body()).get("status").asString()).isEqualTo("DISABLED");

        HttpResponse<String> imported = sendWithCsrf(client, "POST", "/admin/apps/app_1/users/import",
                "{\"users\":[{\"openId\":\"u1\",\"status\":\"ENABLED\"}]}", csrf);
        assertThat(imported.statusCode()).isEqualTo(200);
        assertThat(JsonSupport.readTree(imported.body()).get("upserted").asInt()).isEqualTo(1);

        HttpResponse<String> patched = sendWithCsrf(client, "PATCH", "/admin/apps/app_1",
                "{\"userAuthMode\":\"PASSTHROUGH\"}", csrf);
        assertThat(patched.statusCode()).isEqualTo(200);
        assertThat(JsonSupport.readTree(patched.body()).get("userAuthMode").asString())
                .isEqualTo("PASSTHROUGH");
        verify(appRepository).updateUserAuthMode("app_1", "PASSTHROUGH");
        verify(adminAuditRepository, org.mockito.Mockito.times(3)).insert(any());
    }

    @Test
    void ssoUserCanOnlyUseSsoAndAdminCannotLoginToSso() throws Exception {
        String hash = new Argon2idPasswordHasher().hash(PASSWORD);
        Instant now = Instant.now();
        rows.put(3L, new PlatformUser(3L, "sso-user", hash, PlatformUserRole.USER,
                PlatformUser.STATUS_ENABLED, null, now, now));
        when(appRepository.findByAppId("app_1")).thenReturn(Optional.of(new AppRecord(
                "app_1", ENC_SSO_SECRET, "sso-app", "ENABLED", List.of(),
                List.of("https://biz.example.com/sso/cb?tenant=1"), "ENFORCED", false)));
        when(ssoTicketRepository.consumeAndReturnUserId(anyString(), eq("app_1")))
                .thenReturn(Optional.of(3L));

        HttpResponse<String> userAdminLogin = send(newClient(), "POST", "/admin/auth/login",
                "{\"username\":\"sso-user\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(userAdminLogin.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(userAdminLogin.body()).get("code").asString()).isEqualTo("40112");

        HttpClient client = newClient();
        String authorizePath = "/sso/authorize?appId=app_1"
                + "&redirectUri=https%3A%2F%2Fbiz.example.com%2Fsso%2Fcb%3Ftenant%3D1&state=s1";
        HttpResponse<String> authorize = sendTo(businessPort, client, "GET", authorizePath, null);
        assertThat(authorize.statusCode()).isEqualTo(302);
        assertThat(authorize.headers().firstValue("location").orElseThrow()).isEqualTo("/sso/login");

        HttpResponse<String> loginPage = sendTo(businessPort, client, "GET", "/sso/login", null);
        assertThat(loginPage.statusCode()).isEqualTo(200);
        String csrf = extractCsrf(loginPage.body());

        HttpResponse<String> submit = sendForm(businessPort, client, "/sso/login",
                "username=sso-user&password=" + PASSWORD + "&csrfToken=" + csrf);
        assertThat(submit.statusCode()).isEqualTo(302);
        String backToAuthorize = submit.headers().firstValue("location").orElseThrow();
        assertThat(backToAuthorize).startsWith("/sso/authorize?");

        HttpResponse<String> issued = sendTo(businessPort, client, "GET", backToAuthorize, null);
        assertThat(issued.statusCode()).isEqualTo(302);
        String redirect = issued.headers().firstValue("location").orElseThrow();
        assertThat(redirect).startsWith("https://biz.example.com/sso/cb?tenant=1&ticket=");
        String ticket = queryParam(redirect, "ticket");
        assertThat(ticket).isNotBlank();

        HttpResponse<String> exchange = sendTo(businessPort, newClient(), "POST", "/sso/ticket/exchange",
                "{\"appId\":\"app_1\",\"secret\":\"" + SSO_SECRET + "\",\"ticket\":\"" + ticket + "\"}");
        assertThat(exchange.statusCode()).isEqualTo(200);
        assertThat(JsonSupport.readTree(exchange.body()).get("userId").asString()).isEqualTo("3");

        // 同一浏览器 Cookie 会发往管理端口，但只有 ssoPrincipal，不能通过 AdminAuthFilter。
        HttpResponse<String> admin = sendTo(ADMIN_PORT, client, "GET", "/admin/apps", null);
        assertThat(admin.statusCode()).isEqualTo(401);
        assertThat(JsonSupport.readTree(admin.body()).get("code").asString()).isEqualTo("40111");
    }

    @Test
    void adminCredentialsAreRejectedBySsoLogin() throws Exception {
        when(appRepository.findByAppId("app_1")).thenReturn(Optional.of(new AppRecord(
                "app_1", ENC_SSO_SECRET, "sso-app", "ENABLED", List.of(),
                List.of("https://biz.example.com/sso/cb?tenant=1"), "ENFORCED", false)));
        HttpClient client = newClient();
        HttpResponse<String> loginPage = sendTo(businessPort, client, "GET", "/sso/login", null);
        String csrf = extractCsrf(loginPage.body());

        HttpResponse<String> submit = sendForm(businessPort, client, "/sso/login",
                "username=admin&password=" + PASSWORD + "&csrfToken=" + csrf);

        assertThat(submit.statusCode()).isEqualTo(401);
        assertThat(submit.body()).contains("用户名或密码错误");

        HttpResponse<String> invalidAuthorize = sendTo(businessPort, newClient(), "GET",
                "/sso/authorize?appId=app_1&redirectUri=https%3A%2F%2Fevil.example.com%2Fcb&state=s1", null);
        assertThat(invalidAuthorize.statusCode()).isEqualTo(400);
        assertThat(JsonSupport.readTree(invalidAuthorize.body()).get("code").asString()).isEqualTo("40001");

        HttpResponse<String> authorize = sendTo(businessPort, client, "GET",
                "/sso/authorize?appId=app_1"
                        + "&redirectUri=https%3A%2F%2Fbiz.example.com%2Fsso%2Fcb%3Ftenant%3D1&state=s1",
                null);
        assertThat(authorize.statusCode()).isEqualTo(302);
        assertThat(authorize.headers().firstValue("location").orElseThrow()).isEqualTo("/sso/login");
    }

    private HttpClient newClient() {
        CookieManager cookies = new CookieManager();
        cookies.setCookiePolicy(CookiePolicy.ACCEPT_ALL);
        return HttpClient.newBuilder().cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(5)).build();
    }

    private HttpResponse<String> send(HttpClient client, String method, String path, String jsonBody)
            throws IOException, InterruptedException {
        return sendTo(ADMIN_PORT, client, method, path, jsonBody);
    }

    private HttpResponse<String> sendTo(int port, HttpClient client, String method, String path, String jsonBody)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (jsonBody == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> sendForm(int port, HttpClient client, String path, String form)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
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

    private static String extractCsrf(String html) {
        Matcher matcher = Pattern.compile("name=\"csrfToken\" value=\"([^\"]+)\"").matcher(html);
        assertThat(matcher.find()).as("csrf token in login form").isTrue();
        return matcher.group(1);
    }

    private static String queryParam(String location, String name) {
        URI uri = URI.create(location);
        String query = uri.getRawQuery();
        if (query == null) {
            return null;
        }
        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && pair[0].equals(name)) {
                return java.net.URLDecoder.decode(pair[1], java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
