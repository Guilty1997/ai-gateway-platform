package com.aigw.gateway.core.model;

/** platform_user 表行投影（passwordHash 为密文，不外泄）。 */
public record PlatformUser(
        long id,
        String username,
        String passwordHash,
        String status,
        java.time.Instant createdAt,
        java.time.Instant updatedAt
) {
    public static final String STATUS_ENABLED = "ENABLED";

    public boolean enabled() {
        return STATUS_ENABLED.equals(status);
    }
}
