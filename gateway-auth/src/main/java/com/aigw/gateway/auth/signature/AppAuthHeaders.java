package com.aigw.gateway.auth.signature;

/** 业务请求认证头（每个头只允许单值，重复头由 Web 适配器拒绝）。 */
public record AppAuthHeaders(
        String appId,
        String userId,
        String timestamp,
        String nonce,
        String signature
) {
}
