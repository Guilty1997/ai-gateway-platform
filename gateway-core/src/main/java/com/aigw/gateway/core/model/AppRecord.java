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
        boolean deleted
) {
    public AppRecord {
        ipWhitelist = ipWhitelist == null ? List.of() : List.copyOf(ipWhitelist);
        redirectUris = redirectUris == null ? List.of() : List.copyOf(redirectUris);
    }

    public boolean enabled() {
        return "ENABLED".equals(status) && !deleted;
    }
}
