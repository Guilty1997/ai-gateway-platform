package com.aigw.gateway.boot.web.sso;

import com.aigw.gateway.core.model.SsoPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

/** SSO 会话读写：只操作 ssoPrincipal，不触碰 adminPrincipal。 */
@Component
public class SsoSessionStore {

    public static final String SSO_PRINCIPAL_ATTRIBUTE = "ssoPrincipal";
    private static final String CSRF_KEY = "aigw.sso.csrf";
    private static final String RETURN_TO_KEY = "aigw.sso.returnTo";
    private static final int CSRF_TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    public String ensureCsrf(HttpSession session) {
        Object existing = session.getAttribute(CSRF_KEY);
        if (existing instanceof String token && !token.isBlank()) {
            return token;
        }
        return rotateCsrf(session);
    }

    public String csrfToken(HttpSession session) {
        Object value = session.getAttribute(CSRF_KEY);
        return value instanceof String token ? token : null;
    }

    public void establish(HttpSession session, SsoPrincipal principal) {
        session.setAttribute(SSO_PRINCIPAL_ATTRIBUTE, principal);
        rotateCsrf(session);
    }

    public SsoPrincipal get(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(SSO_PRINCIPAL_ATTRIBUTE);
        return value instanceof SsoPrincipal principal ? principal : null;
    }

    public void rememberReturnTo(HttpSession session, String target) {
        if (isSafeReturnTo(target)) {
            session.setAttribute(RETURN_TO_KEY, target);
        } else {
            session.removeAttribute(RETURN_TO_KEY);
        }
    }

    public String takeReturnTo(HttpSession session) {
        Object value = session.getAttribute(RETURN_TO_KEY);
        session.removeAttribute(RETURN_TO_KEY);
        return value instanceof String target && isSafeReturnTo(target) ? target : null;
    }

    /** SSO 登出/失效只移除 ssoPrincipal，不得影响同一 Session 的管理员身份。 */
    public void clear(HttpSession session) {
        session.removeAttribute(SSO_PRINCIPAL_ATTRIBUTE);
        session.removeAttribute(RETURN_TO_KEY);
    }

    public static boolean isSafeReturnTo(String target) {
        return target != null
                && target.startsWith("/sso/")
                && !target.startsWith("//")
                && target.indexOf('\r') < 0
                && target.indexOf('\n') < 0;
    }

    /** 返回当前请求的平台内相对地址，供登录后回跳。 */
    public static String currentRelativeUrl(HttpServletRequest request) {
        String query = request.getQueryString();
        String target = query == null || query.isBlank()
                ? request.getRequestURI()
                : request.getRequestURI() + "?" + query;
        return isSafeReturnTo(target) ? target : "/sso/login";
    }

    private static String rotateCsrf(HttpSession session) {
        byte[] bytes = new byte[CSRF_TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.setAttribute(CSRF_KEY, token);
        return token;
    }
}
