package com.aigw.gateway.core.model;

import java.time.Instant;

/** platform_user 表行投影（passwordHash 为密文，不外泄）。 */
public record PlatformUser(
        long id,
        String username,
        String passwordHash,
        PlatformUserRole role,
        String status,
        Instant passwordChangedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static final String STATUS_ENABLED = "ENABLED";
    public static final String STATUS_DISABLED = "DISABLED";
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_USER = "USER";

    /** 兼容旧构造：未显式提供角色时视作 ADMIN，密码戳为空。 */
    public PlatformUser(long id, String username, String passwordHash, String status,
                        Instant createdAt, Instant updatedAt) {
        this(id, username, passwordHash, PlatformUserRole.ADMIN, status, null, createdAt, updatedAt);
    }

    public boolean enabled() {
        return STATUS_ENABLED.equals(status);
    }

    public boolean admin() {
        return role == PlatformUserRole.ADMIN;
    }

    public boolean enabledAdmin() {
        return admin() && enabled();
    }
}
