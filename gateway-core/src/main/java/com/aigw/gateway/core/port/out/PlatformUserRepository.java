package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.PlatformUser;

import java.util.Optional;

/** platform_user 仓储端口（实现位于 gateway-infra.jdbc）。 */
public interface PlatformUserRepository {

    Optional<PlatformUser> findByUsername(String username);

    /** 是否存在任意用户（引导首次启动创建初始管理员时判断）。 */
    boolean existsAny();

    /** 插入用户（username + 已哈希密码），返回自增 id。 */
    long insert(String username, String passwordHash);
}
