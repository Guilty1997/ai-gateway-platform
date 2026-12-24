package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.auth.AdminUserService;
import com.aigw.gateway.audit.AdminAuditService;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.PlatformUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 平台用户管理接口（仅管理端口；写操作需会话 + CSRF，由 AdminAuthFilter 保证）。 */
@RestController
@RequestMapping("/admin/users")
public class AdminUserController {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private final AdminUserService userService;
    private final AdminAuditService auditService;
    private final ServletClientIpAdapter ipAdapter;

    public AdminUserController(AdminUserService userService, AdminAuditService auditService,
                               ServletClientIpAdapter ipAdapter) {
        this.userService = userService;
        this.auditService = auditService;
        this.ipAdapter = ipAdapter;
    }

    /** 创建用户请求：role 必填。 */
    public record CreateUserRequest(String username, String password, String role) {
    }

    /** 更新用户请求：status/role 至少提供一个。 */
    public record UpdateUserRequest(String status, String role) {
    }

    /** 管理员重置密码请求。 */
    public record ResetPasswordRequest(String newPassword) {
    }

    /** 列表视图：绝不返回 passwordHash。 */
    public record UserView(String userId, String username, String role, String status, Instant passwordChangedAt,
                           Instant createdAt, Instant updatedAt) {
        static UserView of(PlatformUser user) {
            return new UserView(String.valueOf(user.id()), user.username(), user.role().name(), user.status(),
                    user.passwordChangedAt(), user.createdAt(), user.updatedAt());
        }
    }

    /** 分页契约：page 从 0 起，size 默认 20 最大 100，响应 {items,total,page,size}。 */
    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) Integer page,
                                    @RequestParam(required = false) Integer size,
                                    @RequestParam(required = false) String role,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(required = false) String keyword) {
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : size;
        if (pageNo < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "page 必须 >= 0 且 size 范围 1..100");
        }
        List<UserView> all = userService.listUsers(role, status, keyword).stream().map(UserView::of).toList();
        long offset = (long) pageNo * pageSize;
        int from = offset >= all.size() ? all.size() : (int) offset;
        int to = Math.min(from + pageSize, all.size());
        return Map.of(
                "items", all.subList(from, to),
                "total", all.size(),
                "page", pageNo,
                "size", pageSize);
    }

    @PostMapping
    public ResponseEntity<UserView> create(@RequestBody CreateUserRequest body, HttpServletRequest request) {
        if (body == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        AdminSession current = AdminPrincipalSupport.require(request);
        PlatformUser created = auditService.audited(current.username(), ipAdapter.resolve(request),
                "ADMIN_USER_CREATE", "PLATFORM_USER", body.username(),
                null,
                () -> userService.createUser(body.username(), body.password(), body.role()),
                AdminUserController::userSummary);
        return ResponseEntity.status(HttpStatus.CREATED).body(UserView.of(created));
    }

    @PatchMapping("/{id}")
    public UserView update(@PathVariable long id, @RequestBody UpdateUserRequest body,
                           HttpServletRequest request) {
        AdminSession current = AdminPrincipalSupport.require(request);
        if (current == null || body == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        PlatformUser updated = auditService.audited(current.username(), ipAdapter.resolve(request),
                "ADMIN_USER_UPDATE", "PLATFORM_USER", String.valueOf(id),
                () -> userSummary(userService.getUser(id)),
                () -> userService.updateUser(current.userId(), id, body.status(), body.role()),
                AdminUserController::userSummary);
        return UserView.of(updated);
    }

    /** 重置目标平台账号密码并立即使其旧会话失效。 */
    @PostMapping("/{id}/reset-password")
    public ResponseEntity<Void> resetPassword(@PathVariable long id, @RequestBody ResetPasswordRequest body,
                                              HttpServletRequest request) {
        if (body == null || body.newPassword() == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "newPassword 必填");
        }
        AdminSession current = AdminPrincipalSupport.require(request);
        auditService.audited(current.username(), ipAdapter.resolve(request),
                "ADMIN_USER_RESET_PASSWORD", "PLATFORM_USER", String.valueOf(id),
                () -> userSummary(userService.getUser(id)),
                () -> userService.resetPassword(id, body.newPassword()),
                AdminUserController::userSummary);
        return ResponseEntity.noContent().build();
    }

    private record UserAuditSummary(String userId, String username, String role, String status,
                                    Instant passwordChangedAt) {
    }

    private static UserAuditSummary userSummary(PlatformUser user) {
        return new UserAuditSummary(String.valueOf(user.id()), user.username(), user.role().name(),
                user.status(), user.passwordChangedAt());
    }
}
