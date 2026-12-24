package com.aigw.gateway.auth.app;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.port.AppUserMetrics;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 业务用户准入服务：ENFORCED 要求本 app 已登记且启用，PASSTHROUGH 保持旧契约。
 */
@Service
public final class AppUserAdmissionService {

    private static final Logger log = LoggerFactory.getLogger(AppUserAdmissionService.class);

    private final AppUserRepository users;
    private final AppUserMetrics metrics;

    public AppUserAdmissionService(AppUserRepository users, AppUserMetrics metrics) {
        this.users = users;
        this.metrics = metrics;
    }

    /**
     * 按应用策略检查业务用户准入。
     *
     * @param appId 应用标识
     * @param openId 业务用户标识
     * @param userAuthMode 应用级准入模式
     * @throws ApiException 未登记或已禁用时统一返回 40302
     */
    public void check(String appId, String openId, String userAuthMode) {
        if (AppRecord.USER_AUTH_PASSTHROUGH.equals(userAuthMode)) {
            log.warn("app {} uses PASSTHROUGH for app_user admission; bypassing registry check", appId);
            metrics.passthrough(appId);
            return;
        }
        Optional<AppUser> found = users.findByAppIdAndOpenId(appId, openId);
        if (found.isEmpty()) {
            metrics.admissionRejected(appId, "NOT_REGISTERED");
            throw new ApiException(ErrorCode.AGENT_FORBIDDEN);
        }
        if (!found.get().enabled()) {
            metrics.admissionRejected(appId, "DISABLED");
            throw new ApiException(ErrorCode.AGENT_FORBIDDEN);
        }
    }
}
