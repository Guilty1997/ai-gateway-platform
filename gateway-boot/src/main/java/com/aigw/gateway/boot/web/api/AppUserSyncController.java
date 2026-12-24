package com.aigw.gateway.boot.web.api;

import com.aigw.gateway.auth.app.AppUserSyncService;
import com.aigw.gateway.boot.web.api.filter.AppUserSyncFilter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 业务侧批量同步本 app 业务用户的入口。 */
@RestController
@RequestMapping("/api/app/users")
public class AppUserSyncController {

    private final AppUserSyncService syncService;

    public AppUserSyncController(AppUserSyncService syncService) {
        this.syncService = syncService;
    }

    /** 幂等 upsert 预先由 Filter 验签并校验的用户列表，作用域固定为可信 appId。 */
    @PostMapping("/sync")
    public Map<String, Object> sync(HttpServletRequest request) {
        Object value = request.getAttribute(AppUserSyncFilter.CONTEXT_ATTRIBUTE);
        if (!(value instanceof AppUserSyncFilter.SyncContext context)) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "用户同步上下文缺失");
        }
        int upserted = syncService.upsertAll(context.appId(), context.users());
        return Map.of("upserted", upserted);
    }
}
