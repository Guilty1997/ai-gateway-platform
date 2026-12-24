package com.aigw.gateway.boot.web.sso;

import com.aigw.gateway.boot.web.support.ErrorResponseWriter;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.model.SsoPrincipal;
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

/** SSO 精确路径守卫：只认 ssoPrincipal，登录表单校验 CSRF，ticket exchange 不使用会话。 */
public final class SsoSecurityFilter implements Filter, Ordered {

    public static final String PRINCIPAL_ATTRIBUTE = "ssoPrincipal";

    private final SsoSessionStore sessions;

    public SsoSecurityFilter(SsoSessionStore sessions) {
        this.sessions = sessions;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 40;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        String path = req.getRequestURI();
        String method = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase();

        if ("POST".equals(method) && "/sso/ticket/exchange".equals(path)) {
            chain.doFilter(request, response);
            return;
        }
        if ("GET".equals(method) && "/sso/login".equals(path)) {
            chain.doFilter(request, response);
            return;
        }
        if ("POST".equals(method) && "/sso/login".equals(path)) {
            if (!csrfValid(req)) {
                ErrorResponseWriter.writeJson(resp, ErrorCode.BAD_REQUEST, "CSRF 校验失败", null);
                return;
            }
            chain.doFilter(request, response);
            return;
        }
        if ("GET".equals(method) && "/sso/authorize".equals(path)) {
            HttpSession session = req.getSession(false);
            SsoPrincipal principal = sessions.get(session);
            if (principal != null && principal.role() == PlatformUserRole.USER) {
                req.setAttribute(PRINCIPAL_ATTRIBUTE, principal);
            }
            chain.doFilter(request, response);
            return;
        }
        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    private boolean csrfValid(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        String expected = session == null ? null : sessions.csrfToken(session);
        String supplied = req.getParameter("csrfToken");
        if (expected == null || supplied == null) {
            return false;
        }
        return MessageDigest.isEqual(supplied.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

}
