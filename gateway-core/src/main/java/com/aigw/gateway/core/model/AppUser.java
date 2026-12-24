package com.aigw.gateway.core.model;

import java.time.Instant;

/** app_user 表行投影，按 app 维度登记业务用户。 */
public record AppUser(
        long id,
        String appId,
        String openId,
        String displayName,
        String status,
        Long platformUserId,
        Instant createdAt,
        Instant updatedAt
) {
    public static final String STATUS_ENABLED = "ENABLED";
    public static final String STATUS_DISABLED = "DISABLED";

    public boolean enabled() {
        return STATUS_ENABLED.equals(status);
    }
}
