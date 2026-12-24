package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.auth.AdminLoginService;
import com.aigw.gateway.auth.AdminUserService;
import com.aigw.gateway.audit.AdminAuditService;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.PlatformUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/** 管理端认证接口：登录、登出、会话查询与修改密码。 */
@RestController
@RequestMapping("/admin/auth")
public class AdminAuthController {

    private final AdminLoginService loginService;
    private final AdminUserService userService;
    private final AdminSessionStore sessions;
    private final AdminAuditService auditService;
    private final ServletClientIpAdapter ipAdapter;

    public AdminAuthController(AdminLoginService loginService, AdminUserService userService,
                               AdminSessionStore sessions, AdminAuditService auditService,
                               ServletClientIpAdapter ipAdapter) {
        this.loginService = loginService;
        this.userService = userService;
        this.sessions = sessions;
        this.auditService = auditService;
        this.ipAdapter = ipAdapter;
    }

    /** 登录请求：username 与明文 password。 */
    public record LoginRequest(String username, String password) {
    }

    /** 改密请求：旧密码 oldPassword 与新密码 newPassword。 */
    public record ChangePasswordRequest(String oldPassword, String newPassword) {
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
                "role", authenticated.role().name(),
                "csrfToken", csrf);
    }

    /** whoami：页面刷新后恢复登录态（含当前 CSRF token）；未登录 40111。 */
    @GetMapping("/session")
    public Map<String, Object> session(HttpServletRequest request) {
        AdminSession current = AdminPrincipalSupport.require(request);
        HttpSession httpSession = request.getSession(false);
        return Map.of(
                "userId", current.userId(),
                "username", current.username(),
                "role", current.role().name(),
                "csrfToken", sessions.csrfToken(httpSession));
    }

    /** 修改当前登录管理员的密码：需会话 + CSRF（由 AdminAuthFilter 保证），成功返回 204。 */
    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@RequestBody ChangePasswordRequest body,
                                               HttpServletRequest request) {
        AdminSession current = AdminPrincipalSupport.require(request);
        if (body == null || body.oldPassword() == null || body.newPassword() == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "oldPassword 与 newPassword 必填");
        }
        String sourceIp = ipAdapter.resolve(request);
        auditService.audited(current.username(), sourceIp, "ADMIN_CHANGE_PASSWORD",
                "PLATFORM_USER", String.valueOf(current.userId()),
                () -> Map.of("userId", String.valueOf(current.userId()), "username", current.username()),
                () -> userService.changePassword(current.userId(), body.oldPassword(), body.newPassword()),
                AdminAuthController::passwordAfterSummary);
        request.changeSessionId();
        return ResponseEntity.noContent().build();
    }

    /** 登出：只移除管理员 principal，不影响 SSO principal。 */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        HttpSession httpSession = request.getSession(false);
        if (httpSession != null) {
            sessions.clear(httpSession);
        }
        return ResponseEntity.noContent().build();
    }

    private record PasswordAuditSummary(String userId, String username, Instant passwordChangedAt) {
    }

    private static PasswordAuditSummary passwordAfterSummary(PlatformUser user) {
        return new PasswordAuditSummary(String.valueOf(user.id()), user.username(), user.passwordChangedAt());
    }
}
