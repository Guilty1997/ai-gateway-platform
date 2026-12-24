package com.aigw.gateway.core.model;

import java.time.Instant;

/** 当前登录管理员的会话身份（不依赖 Servlet，供 Filter/审计传递）。 */
public record AdminSession(long userId, String username, PlatformUserRole role, Instant passwordStamp) {

    /** 兼容既有调用：显式无角色输入时仅在测试/兼容路径按 ADMIN 处理，登录流程必须传真实角色。 */
    public AdminSession(long userId, String username) {
        this(userId, username, PlatformUserRole.ADMIN, null);
    }
}
