package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.AppRecord;

import java.util.Optional;

/** app 仓储端口（实现位于 gateway-infra.jdbc）。 */
public interface AppRepository {

    Optional<AppRecord> findByAppId(String appId);

    /** 更新应用业务用户准入模式；只接受 ENFORCED/PASSTHROUGH。 */
    void updateUserAuthMode(String appId, String userAuthMode);
}
