package com.aigw.gateway.boot;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.port.out.AdminAuditRepository;
import com.aigw.gateway.core.port.out.AppUserRepository;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import com.aigw.gateway.core.port.out.SsoTicketRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 可启动空壳冒烟测试：真实 Spring 上下文 + 第二 Tomcat Connector + AdminPortGuardFilter + Actuator。
 * 排除 DataSource/Flyway 自动配置，使测试不依赖本机 PostgreSQL
 * （迁移测试在带 DB 的 CI/Testcontainers 中进行）。
 */
@SpringBootTest(classes = AiGatewayApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.endpoints.web.exposure.include=health,info,prometheus",
                "management.endpoint.health.show-details=never",
                "management.endpoint.health.probes.enabled=true",
                "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"
        })
class GatewayBootSmokeTest {

    private static final int ADMIN_PORT = freePort();
    private static final String MASTER_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("gateway.admin.port", () -> ADMIN_PORT);
        registry.add("gateway.crypto.master-key", () -> MASTER_KEY);
    }

    @MockitoBean
    PlatformUserRepository platformUserRepository;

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

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    @Test
    void configurationIsBound() {
        assertThat(properties.getAdmin().getPort()).isEqualTo(ADMIN_PORT);
        assertThat(properties.getChat().getTotalTimeoutMs()).isEqualTo(120_000L);
        assertThat(properties.getTool().getMaxPoolSize()).isEqualTo(32);
        assertThat(properties.getSecurity().getTrustedProxies()).isEmpty();
    }

    @Test
    void actuatorAndAdminPathsAreIsolatedByPort() throws Exception {
        // 业务端口不暴露 actuator 与 admin
        assertThat(get("http://127.0.0.1:" + businessPort + "/actuator/health")).isEqualTo(404);
        assertThat(get("http://127.0.0.1:" + businessPort + "/actuator/prometheus")).isEqualTo(404);
        assertThat(get("http://127.0.0.1:" + businessPort + "/admin/apps")).isEqualTo(404);
        assertThat(get("http://127.0.0.1:" + businessPort + "/admin/auth/session")).isEqualTo(404);

        // 管理端口健康检查与探针 200
        assertThat(get("http://127.0.0.1:" + ADMIN_PORT + "/actuator/health")).isEqualTo(200);
        assertThat(get("http://127.0.0.1:" + ADMIN_PORT + "/actuator/health/liveness")).isEqualTo(200);
        assertThat(get("http://127.0.0.1:" + ADMIN_PORT + "/actuator/health/readiness")).isEqualTo(200);

        // 管理端口 /admin/** 需要登录会话；未登录 401 统一 JSON
        HttpResponse<String> unauthorized = getFull("http://127.0.0.1:" + ADMIN_PORT + "/admin/apps");
        assertThat(unauthorized.statusCode()).isEqualTo(401);
        assertThat(unauthorized.body()).contains("\"code\":\"40111\"");

        HttpResponse<String> session = getFull("http://127.0.0.1:" + ADMIN_PORT + "/admin/auth/session");
        assertThat(session.statusCode()).isEqualTo(401);
        assertThat(session.body()).contains("\"code\":\"40111\"");

        // 管理端口不暴露业务接口
        assertThat(get("http://127.0.0.1:" + ADMIN_PORT + "/api/ai/chat")).isEqualTo(404);
    }

    private int get(String url) throws IOException, InterruptedException {
        return getFull(url).statusCode();
    }

    private HttpResponse<String> getFull(String url) throws IOException, InterruptedException {
        return client.send(
                HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
