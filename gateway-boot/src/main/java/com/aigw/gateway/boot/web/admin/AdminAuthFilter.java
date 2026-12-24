package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.boot.web.support.ErrorResponseWriter;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.metrics.MetricsNames;
import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.Ordered;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.Set;

/**
 * 管理端认证 Filter（仅管理端口 /admin/**）：
 * <ul>
 *   <li>白名单仅放行登录与登出：POST /admin/auth/login、POST /admin/auth/logout；</li>
 *   <li>其余路径必须存在 adminPrincipal，并每次回查数据库角色/状态/密码戳，否则 40111；</li>
 *   <li>非 GET 请求校验 {@code X-CSRF-Token} 与 Session 中 token 常量时间比较，
 *       失败 40114（403）；</li>
 *   <li>不拦截 actuator 探针/指标；业务端口不处理（由 AdminPortGuardFilter 拒绝 404）。</li>
 * </ul>
 */
public final class AdminAuthFilter implements Filter, Ordered {

    public static final String PRINCIPAL_ATTRIBUTE = "adminPrincipal";
    private static final Set<String> WHITELIST = Set.of(
            "POST /admin/auth/login",
            "POST /admin/auth/logout");

    private final int adminPort;
    private final AdminSessionStore sessions;
    private final PlatformUserRepository users;
    private final MeterRegistry metrics;

    public AdminAuthFilter(int adminPort, AdminSessionStore sessions, PlatformUserRepository users,
                           MeterRegistry metrics) {
        this.adminPort = adminPort;
        this.sessions = sessions;
        this.users = users;
        this.metrics = metrics;
    }

    /** 兼容测试/无指标场景的构造器。 */
    public AdminAuthFilter(int adminPort, AdminSessionStore sessions, PlatformUserRepository users) {
        this(adminPort, sessions, users, null);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        String path = req.getRequestURI();

        boolean adminPortRequest = req.getLocalPort() == adminPort;
        boolean adminPath = path.equals("/admin") || path.startsWith("/admin/");
        if (!adminPortRequest || !adminPath) {
            chain.doFilter(request, response);
            return;
        }

        String method = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase();
        if (WHITELIST.contains(method + " " + path)) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession httpSession = req.getSession(false);
        AdminSession admin = httpSession == null ? null : sessions.get(httpSession);
        if (admin == null) {
            reject(resp, "missing");
            return;
        }
        if (admin.role() != PlatformUserRole.ADMIN) {
            sessions.clear(httpSession);
            reject(resp, "role");
            return;
        }

        PlatformUser current = users.findById(admin.userId()).orElse(null);
        if (current == null) {
            sessions.clear(httpSession);
            reject(resp, "missing");
            return;
        }
        if (current.role() != PlatformUserRole.ADMIN) {
            sessions.clear(httpSession);
            reject(resp, "role");
            return;
        }
        if (!current.enabled()) {
            sessions.clear(httpSession);
            reject(resp, "disabled");
            return;
        }
        if (!Objects.equals(admin.passwordStamp(), current.passwordChangedAt())) {
            sessions.clear(httpSession);
            reject(resp, "password_stamp");
            return;
        }

        if (!"GET".equals(method) && !isCsrfValid(req, httpSession)) {
            recordRejected("csrf");
            ErrorResponseWriter.writeJson(resp, ErrorCode.ADMIN_CSRF_INVALID, null, null);
            return;
        }

        req.setAttribute(PRINCIPAL_ATTRIBUTE, admin);
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse resp, String reason) throws IOException {
        recordRejected(reason);
        ErrorResponseWriter.writeJson(resp, ErrorCode.ADMIN_UNAUTHORIZED, null, null);
    }

    private void recordRejected(String reason) {
        if (metrics != null) {
            metrics.counter(MetricsNames.ADMIN_AUTH_REJECTED, "reason", reason).increment();
        }
    }

    private boolean isCsrfValid(HttpServletRequest req, HttpSession httpSession) {
        String supplied = req.getHeader("X-CSRF-Token");
        String expected = sessions.csrfToken(httpSession);
        if (supplied == null || expected == null) {
            return false;
        }
        return MessageDigest.isEqual(
                supplied.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }
}
