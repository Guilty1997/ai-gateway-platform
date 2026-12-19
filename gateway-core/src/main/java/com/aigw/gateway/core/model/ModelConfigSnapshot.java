package com.aigw.gateway.core.model;

/**
 * 模型配置快照：准备段读取模型配置后固化，整次请求只使用该快照，
 * 避免请求中途后台改配置导致前后调用参数不一致。
 */
public record ModelConfigSnapshot(
        long modelId,
        String provider,
        String baseUrl,
        String apiKey,
        String modelName,
        long timeoutMs,
        long connectTimeoutMs,
        int contextWindow,
        int maxOutputTokens,
        String version
) {
    @Override
    public String toString() {
        return "ModelConfigSnapshot[modelId=" + modelId
                + ", provider=" + provider
                + ", baseUrl=" + baseUrl
                + ", apiKey=***"
                + ", modelName=" + modelName
                + ", timeoutMs=" + timeoutMs
                + ", connectTimeoutMs=" + connectTimeoutMs
                + ", contextWindow=" + contextWindow
                + ", maxOutputTokens=" + maxOutputTokens
                + ", version=" + version + "]";
    }
}
