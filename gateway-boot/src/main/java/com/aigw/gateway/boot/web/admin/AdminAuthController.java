package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.auth.AdminLoginService;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 管理端认证接口：登录、登出、会话查询。 */
@RestController
@RequestMapping("/admin/auth")
public class AdminAuthController {

    private final AdminLoginService loginService;
    private final AdminSessionStore sessions;

    public AdminAuthController(AdminLoginService loginService, AdminSessionStore sessions) {
        this.loginService = loginService;
        this.sessions = sessions;
    }

    public record LoginRequest(String username, String password) {
    }

    /** 登录成功：更换 session id、下发 HttpOnly 会话 Cookie 与 CSRF token。 */
    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest body, HttpServletRequest request) {
        if (body == null || body.username() == null || body.password() == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "username and password are required");
        }
        AdminSession authenticated = loginService.authenticate(
                body.username().trim(), body.password(), request.getRemoteAddr());
        String csrf = sessions.establish(request, authenticated);
        return Map.of(
                "userId", authenticated.userId(),
                "username", authenticated.username(),
                "csrfToken", csrf);
    }

    /** whoami：页面刷新后恢复登录态（含当前 CSRF token）；未登录 40111。 */
    @GetMapping("/session")
    public Map<String, Object> session(HttpServletRequest request) {
        HttpSession httpSession = request.getSession(false);
        AdminSession current = httpSession == null ? null : sessions.get(httpSession);
        if (current == null) {
            throw new ApiException(ErrorCode.ADMIN_UNAUTHORIZED);
        }
        return Map.of(
                "userId", current.userId(),
                "username", current.username(),
                "csrfToken", sessions.csrfToken(httpSession));
    }

    /** 登出：销毁会话。 */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        HttpSession httpSession = request.getSession(false);
        if (httpSession != null) {
            sessions.clear(httpSession);
        }
        return ResponseEntity.noContent().build();
    }
}
