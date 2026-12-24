package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** platform_user 仓储端口（实现位于 gateway-infra.jdbc）。 */
public interface PlatformUserRepository {

    Optional<PlatformUser> findByUsername(String username);

    Optional<PlatformUser> findById(long id);

    List<PlatformUser> findAll();

    boolean existsByUsername(String username);

    /** 是否存在任意用户（引导首次启动创建初始管理员时判断）。 */
    boolean existsAny();

    /** 插入用户（username + 已哈希密码 + 角色），返回自增 id。 */
    long insert(String username, String passwordHash, PlatformUserRole role);

    /** 更新密码哈希并写入密码变更时间，使旧会话失效。 */
    void updatePasswordHash(long id, String passwordHash, Instant passwordChangedAt);

    void updateStatus(long id, String status);

    /**
     * 原子禁用：仅保护 role=ADMIN 且 status=ENABLED 的最后一个管理员；
     * USER 不受最后管理员限制。
     *
     * @return true 已禁用；false 目标已非启用状态或已是最后一个启用账号
     */
    boolean disableUnlessLastEnabled(long id);

    /**
     * 原子更新角色与状态，同时阻止禁用或降级最后一个启用管理员。
     *
     * @param id 目标用户 id
     * @param role 新角色
     * @param status 新状态
     * @return true 已更新；false 目标不存在或会移除最后一个启用管理员
     */
    boolean updateRoleAndStatusUnlessLastEnabledAdmin(long id, PlatformUserRole role, String status);
}
