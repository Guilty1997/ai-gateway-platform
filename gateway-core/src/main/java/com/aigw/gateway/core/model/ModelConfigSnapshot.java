package com.aigw.gateway.core.model;

/**
 * 模型配置快照：准备段从 {@code model_config} 读取并固化，
 * 整个请求生命周期只使用该快照。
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
