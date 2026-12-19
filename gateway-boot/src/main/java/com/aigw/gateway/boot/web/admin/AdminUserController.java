package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.auth.AdminUserService;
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

    public AdminUserController(AdminUserService userService) {
        this.userService = userService;
    }

    /** 创建用户请求：username 与明文 password。 */
    public record CreateUserRequest(String username, String password) {
    }

    /** 更新用户状态请求：status 取 ENABLED 或 DISABLED。 */
    public record UpdateStatusRequest(String status) {
    }

    /** 列表视图：绝不返回 passwordHash。 */
    public record UserView(long id, String username, String status, Instant createdAt, Instant updatedAt) {
        static UserView of(PlatformUser user) {
            return new UserView(user.id(), user.username(), user.status(), user.createdAt(), user.updatedAt());
        }
    }

    /** 分页契约：page 从 0 起，size 默认 20 最大 100，响应 {items,total,page,size}。 */
    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) Integer page,
                                    @RequestParam(required = false) Integer size) {
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : size;
        if (pageNo < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "page 必须 >= 0 且 size 范围 1..100");
        }
        List<UserView> all = userService.listUsers().stream().map(UserView::of).toList();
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
    public ResponseEntity<UserView> create(@RequestBody CreateUserRequest body) {
        if (body == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        long id = userService.createUser(body.username(), body.password());
        PlatformUser created = userService.listUsers().stream()
                .filter(u -> u.id() == id)
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INTERNAL_ERROR, "创建用户后回读失败"));
        return ResponseEntity.status(HttpStatus.CREATED).body(UserView.of(created));
    }

    @PatchMapping("/{id}")
    public UserView updateStatus(@PathVariable long id, @RequestBody UpdateStatusRequest body,
                                 HttpServletRequest request) {
        AdminSession current = (AdminSession) request.getAttribute("adminSession");
        if (current == null || body == null) {
            throw new ApiException(ErrorCode.ADMIN_UNAUTHORIZED);
        }
        userService.setStatus(current.userId(), id, body.status());
        PlatformUser updated = userService.listUsers().stream()
                .filter(u -> u.id() == id)
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INTERNAL_ERROR, "更新用户后回读失败"));
        return UserView.of(updated);
    }
}
