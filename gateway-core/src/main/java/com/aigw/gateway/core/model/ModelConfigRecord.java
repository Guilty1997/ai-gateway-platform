package com.aigw.gateway.core.model;

/** model_config 表行投影（apiKeyEnc 为密文，不得直接用于调用）。 */
public record ModelConfigRecord(
        long id,
        String provider,
        String baseUrl,
        String apiKeyEnc,
        String modelName,
        boolean enabled,
        long timeoutMs,
        long connectTimeoutMs,
        int contextWindow,
        int maxOutputTokens,
        boolean deleted
) {
    public boolean available() {
        return enabled && !deleted;
    }
}
