package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.auth.app.AdminAppUserService;
import com.aigw.gateway.audit.AdminAuditService;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 管理端业务用户接口（按 app 隔离，写操作需 ADMIN + CSRF + 审计）。 */
@RestController
@RequestMapping("/admin/apps/{appId}/users")
public class AdminAppUserController {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private final AdminAppUserService userService;
    private final AdminAuditService auditService;
    private final ServletClientIpAdapter ipAdapter;

    public AdminAppUserController(AdminAppUserService userService, AdminAuditService auditService,
                                  ServletClientIpAdapter ipAdapter) {
        this.userService = userService;
        this.auditService = auditService;
        this.ipAdapter = ipAdapter;
    }

    /** 单用户 upsert 请求。 */
    public record UpsertUserRequest(String displayName, String status) {
    }

    /** 批量导入请求，单次最多 500 条。 */
    public record ImportUsersRequest(List<AppUserUpsert> users) {
    }

    /** 业务用户响应视图，不暴露平台关联权限。 */
    public record AppUserView(String id, String appId, String openId, String displayName, String status,
                              String platformUserId, Instant createdAt, Instant updatedAt) {
        static AppUserView of(AppUser user) {
            return new AppUserView(String.valueOf(user.id()), user.appId(), user.openId(), user.displayName(),
                    user.status(), user.platformUserId() == null ? null : String.valueOf(user.platformUserId()),
                    user.createdAt(), user.updatedAt());
        }
    }

    private record AuditSummary(String appId, String openId, String displayName, String status) {
        static AuditSummary of(AppUser user) {
            return new AuditSummary(user.appId(), user.openId(), user.displayName(), user.status());
        }
    }

    /** 分页查询本 app 的业务用户。 */
    @GetMapping
    public Map<String, Object> list(@PathVariable String appId,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) Integer page,
                                    @RequestParam(required = false) Integer size) {
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : size;
        if (pageNo < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "page 必须 >= 0 且 size 范围 1..100");
        }
        AdminAppUserService.AppUserPage result =
                userService.list(appId, status, keyword, pageNo, pageSize);
        List<AppUserView> items = result.items().stream().map(AppUserView::of).toList();
        return Map.of("items", items, "total", result.total(), "page", pageNo, "size", pageSize);
    }

    /** 幂等 upsert 指定业务用户。 */
    @PutMapping("/{openId}")
    public AppUserView upsert(@PathVariable String appId, @PathVariable String openId,
                              @RequestBody UpsertUserRequest body, HttpServletRequest request) {
        if (body == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        AdminSession current = AdminPrincipalSupport.require(request);
        AppUser updated = auditService.audited(current.username(), ipAdapter.resolve(request),
                "APP_USER_UPSERT", "APP_USER", appId + "/" + openId,
                () -> userService.find(appId, openId).map(AuditSummary::of).orElse(null),
                () -> userService.upsert(appId, openId, body.displayName(), body.status()),
                AuditSummary::of);
        return AppUserView.of(updated);
    }

    /** 批量导入业务用户；整批在一个短事务内完成。 */
    @PostMapping("/import")
    public Map<String, Object> importUsers(@PathVariable String appId,
                                           @RequestBody ImportUsersRequest body,
                                           HttpServletRequest request) {
        if (body == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        AdminSession current = AdminPrincipalSupport.require(request);
        int upserted = auditService.audited(current.username(), ipAdapter.resolve(request),
                "APP_USER_IMPORT", "APP", appId,
                null,
                () -> userService.importUsers(appId, body.users()),
                count -> Map.of("appId", appId, "upserted", count));
        return Map.of("upserted", upserted);
    }
}
