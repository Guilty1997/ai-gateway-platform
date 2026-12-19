package com.aigw.gateway.auth.signature;

/** 业务请求认证头（单值，重复头由 Web 适配器在阶段 3 拒绝）。 */
public record AppAuthHeaders(
        String appId,
        String userId,
        String timestamp,
        String nonce,
        String signature
) {
}
