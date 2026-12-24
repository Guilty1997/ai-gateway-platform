package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.auth.app.AdminAppService;
import com.aigw.gateway.audit.AdminAuditService;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.AppRecord;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 管理端应用配置接口；本阶段仅提供业务用户准入模式更新。 */
@RestController
@RequestMapping("/admin/apps")
public class AdminAppController {

    private final AdminAppService appService;
    private final AdminAuditService auditService;
    private final ServletClientIpAdapter ipAdapter;

    public AdminAppController(AdminAppService appService, AdminAuditService auditService,
                              ServletClientIpAdapter ipAdapter) {
        this.appService = appService;
        this.auditService = auditService;
        this.ipAdapter = ipAdapter;
    }

    /** 更新应用请求；userAuthMode 可选但本接口仅接受该字段。 */
    public record UpdateAppRequest(String userAuthMode) {
    }

    /** 更新应用业务用户准入模式并审计前后值。 */
    @PatchMapping("/{appId}")
    public Map<String, Object> update(@PathVariable String appId,
                                      @RequestBody UpdateAppRequest body,
                                      HttpServletRequest request) {
        if (body == null || body.userAuthMode() == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "userAuthMode 必填");
        }
        AdminSession current = AdminPrincipalSupport.require(request);
        AppRecord updated = auditService.audited(current.username(), ipAdapter.resolve(request),
                "APP_UPDATE_USER_AUTH_MODE", "APP", appId,
                () -> appSummary(appService.requireApp(appId)),
                () -> appService.updateUserAuthMode(appId, body.userAuthMode()),
                AdminAppController::appSummary);
        return Map.of("appId", updated.appId(), "userAuthMode", updated.userAuthMode());
    }

    private static Map<String, Object> appSummary(AppRecord app) {
        return Map.of("appId", app.appId(), "userAuthMode", app.userAuthMode());
    }
}
