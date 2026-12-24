package com.aigw.gateway.auth.app;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.port.out.AppRepository;
import org.springframework.stereotype.Service;

/** 管理端应用配置服务：本阶段补齐业务用户准入模式。 */
@Service
public final class AdminAppService {

    private final AppRepository apps;

    public AdminAppService(AppRepository apps) {
        this.apps = apps;
    }

    /**
     * 获取未删除的应用配置。
     *
     * @param appId 应用标识
     * @return 应用记录
     * @throws ApiException 应用不存在时返回 40101
     */
    public AppRecord requireApp(String appId) {
        if (appId == null || appId.isBlank()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "appId 不能为空");
        }
        return apps.findByAppId(appId)
                .orElseThrow(() -> new ApiException(ErrorCode.APP_UNAUTHORIZED));
    }

    /**
     * 更新应用业务用户准入模式。
     *
     * @param appId 应用标识
     * @param modeValue ENFORCED 或 PASSTHROUGH
     * @return 更新后的应用记录
     */
    public AppRecord updateUserAuthMode(String appId, String modeValue) {
        String mode = modeValue == null ? null : modeValue.trim();
        if (!AppRecord.USER_AUTH_ENFORCED.equals(mode) && !AppRecord.USER_AUTH_PASSTHROUGH.equals(mode)) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "userAuthMode 仅允许 ENFORCED 或 PASSTHROUGH");
        }
        AppRecord current = requireApp(appId);
        if (!mode.equals(current.userAuthMode())) {
            apps.updateUserAuthMode(appId, mode);
        }
        return requireApp(appId);
    }
}
