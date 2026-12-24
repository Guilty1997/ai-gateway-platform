package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;

import java.util.List;
import java.util.Optional;

/** app_user 仓储端口（实现位于 gateway-infra.jdbc）。 */
public interface AppUserRepository {

    Optional<AppUser> findByAppIdAndOpenId(String appId, String openId);

    long countByApp(String appId, String status, String keyword);

    List<AppUser> findByApp(String appId, String status, String keyword, int offset, int limit);

    AppUser upsert(String appId, AppUserUpsert input);

    void upsertAll(String appId, List<AppUserUpsert> inputs);
}
