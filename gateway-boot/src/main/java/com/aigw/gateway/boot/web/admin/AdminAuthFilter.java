package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.boot.web.support.ErrorResponseWriter;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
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
import java.util.Set;

/**
 * 管理端认证 Filter（仅管理端口 /admin/**）：
 * <ul>
 *   <li>白名单放行（不做认证也不做 CSRF）：POST /admin/auth/login、POST /admin/auth/logout、
 *       GET /admin/auth/session；</li>
 *   <li>其余路径必须存在 AdminSession，否则 40111（统一 JSON）；</li>
 *   <li>非 GET 请求校验 {@code X-CSRF-Token} 与 Session 中 token 常量时间比较，
 *       失败 40114（403）；</li>
 *   <li>不拦截 actuator 探针/指标；业务端口不处理（由 AdminPortGuardFilter 拒绝 404）。</li>
 * </ul>
 */
public class AdminAuthFilter implements Filter, Ordered {

    private static final Set<String> WHITELIST = Set.of(
            "POST /admin/auth/login",
            "POST /admin/auth/logout",
            "GET /admin/auth/session");

    private final int adminPort;
    private final AdminSessionStore sessions;

    public AdminAuthFilter(int adminPort, AdminSessionStore sessions) {
        this.adminPort = adminPort;
        this.sessions = sessions;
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
            ErrorResponseWriter.writeJson(resp, ErrorCode.ADMIN_UNAUTHORIZED, null, null);
            return;
        }

        if (!"GET".equals(method) && !isCsrfValid(req, httpSession)) {
            ErrorResponseWriter.writeJson(resp, ErrorCode.ADMIN_CSRF_INVALID, null, null);
            return;
        }

        // 写入当前登录身份，供 Controller / 后续审计取 operator
        req.setAttribute("adminSession", admin);
        chain.doFilter(request, response);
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
