package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.PlatformUser;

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

    /** 插入用户（username + 已哈希密码），返回自增 id。 */
    long insert(String username, String passwordHash);

    void updatePasswordHash(long id, String passwordHash);

    void updateStatus(long id, String status);

    /**
     * 原子禁用：仅当该用户当前为启用状态且库中启用用户数大于 1 时置为 DISABLED，
     * 避免「先查启用人数再更新」的并发窗口。
     *
     * @return true 已禁用；false 目标已非启用状态或已是最后一个启用账号
     */
    boolean disableUnlessLastEnabled(long id);
}
