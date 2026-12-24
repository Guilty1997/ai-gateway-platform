package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.core.model.AdminSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * 管理端会话读写（基于 HttpSession）。会话 id 由容器管理，Cookie 属性
 * （HttpOnly/Secure/SameSite=Lax）在 application.yml 配置。
 */
@Component
public class AdminSessionStore {

    public static final String ADMIN_PRINCIPAL_ATTRIBUTE = "adminPrincipal";
    private static final String CSRF_KEY = "aigw.admin.csrf";
    private static final int CSRF_TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 登录成功后调用：更换 session id 防会话固定，写入身份与 CSRF token，返回 token。 */
    public String establish(HttpServletRequest request, AdminSession adminSession) {
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        session.setAttribute(ADMIN_PRINCIPAL_ATTRIBUTE, adminSession);
        String csrf = newCsrfToken();
        session.setAttribute(CSRF_KEY, csrf);
        return csrf;
    }

    public AdminSession get(HttpSession session) {
        Object value = session.getAttribute(ADMIN_PRINCIPAL_ATTRIBUTE);
        return value instanceof AdminSession s ? s : null;
    }

    public String csrfToken(HttpSession session) {
        Object value = session.getAttribute(CSRF_KEY);
        return value instanceof String s ? s : null;
    }

    public void clear(HttpSession session) {
        // 只清理管理员身份，不能影响同一 HttpSession 中的 SSO principal。
        session.removeAttribute(ADMIN_PRINCIPAL_ATTRIBUTE);
        session.removeAttribute(CSRF_KEY);
    }

    private static String newCsrfToken() {
        byte[] bytes = new byte[CSRF_TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
