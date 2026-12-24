package com.aigw.gateway.core.model;

import java.util.List;

/** app 表行投影（secretEnc 为密文）。 */
public record AppRecord(
        String appId,
        String secretEnc,
        String name,
        String status,
        List<String> ipWhitelist,
        List<String> redirectUris,
        String userAuthMode,
        boolean deleted
) {
    public static final String USER_AUTH_ENFORCED = "ENFORCED";
    public static final String USER_AUTH_PASSTHROUGH = "PASSTHROUGH";

    /** 兼容旧测试/调用：旧记录默认使用新应用策略 ENFORCED。 */
    public AppRecord(String appId, String secretEnc, String name, String status,
                     List<String> ipWhitelist, List<String> redirectUris, boolean deleted) {
        this(appId, secretEnc, name, status, ipWhitelist, redirectUris, USER_AUTH_ENFORCED, deleted);
    }

    public AppRecord {
        ipWhitelist = ipWhitelist == null ? List.of() : List.copyOf(ipWhitelist);
        redirectUris = redirectUris == null ? List.of() : List.copyOf(redirectUris);
        userAuthMode = userAuthMode == null || userAuthMode.isBlank() ? USER_AUTH_ENFORCED : userAuthMode;
    }

    public boolean enabled() {
        return "ENABLED".equals(status) && !deleted;
    }

    public boolean passthroughAppUsers() {
        return USER_AUTH_PASSTHROUGH.equals(userAuthMode);
    }
}
