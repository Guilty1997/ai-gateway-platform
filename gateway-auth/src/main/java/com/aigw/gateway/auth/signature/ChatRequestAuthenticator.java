package com.aigw.gateway.auth.signature;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.port.NonceStore;

/**
 * 业务请求认证门面：头部格式 → 时间戳窗口 → 验签 → nonce 原子消耗。
 *
 * <p>验签通过后才消耗 nonce，避免未授权请求占用缓存。
 * 不依赖 Servlet API，Web 层负责提取单值头与原始 body。
 */
public final class ChatRequestAuthenticator {

    private final SignatureVerifier verifier;
    private final NonceStore nonceStore;

    public ChatRequestAuthenticator(SignatureVerifier verifier, NonceStore nonceStore) {
        this.verifier = verifier;
        this.nonceStore = nonceStore;
    }

    /**
     * 校验请求认证；任一环节失败抛对应 ApiException。
     *
     * @param secret   解密后的应用 secret
     * @param method   HTTP 方法
     * @param path     原始请求路径（不含 query）
     * @param headers  认证头
     * @param rawBody  原始请求体
     * @param nowMs    当前时间（毫秒，注入便于测试）
     * @throws ApiException 头格式、时间戳、签名校验失败，或 nonce 重放/容量已满
     */
    public void authenticate(String secret, String method, String path,
                             AppAuthHeaders headers, byte[] rawBody, long nowMs) {
        verifier.validateHeaders(headers);
        authenticateVerifiedHeaders(secret, method, path, headers, rawBody, nowMs);
    }

    /**
     * 调用方已完成头部格式校验（如预检阶段先查应用），
     * 跳过重复的 {@code validateHeaders}，
     * 执行时间戳窗口 → 验签 → nonce 消耗。
     *
     * @param secret   解密后的应用 secret
     * @param method   HTTP 方法
     * @param path     原始请求路径（不含 query）
     * @param headers  已通过格式校验的认证头
     * @param rawBody  原始请求体
     * @param nowMs    当前时间（毫秒）
     * @throws ApiException 时间戳、签名校验失败，或 nonce 重放/容量已满
     */
    public void authenticateVerifiedHeaders(String secret, String method, String path,
                                            AppAuthHeaders headers, byte[] rawBody, long nowMs) {
        verifyOnly(secret, method, path, headers, rawBody, nowMs);
        consumeNonce(headers.appId(), headers.nonce());
    }

    /**
     * 只校验时间戳与签名，不消耗 nonce。
     *
     * <p>用于业务预检把 nonce 消耗延后到用户/Agent 授权之后，避免未授权请求污染去重缓存。
     *
     * @param secret   解密后的应用 secret
     * @param method   HTTP 方法
     * @param path     原始请求路径
     * @param headers  已通过格式校验的认证头
     * @param rawBody  原始请求体
     * @param nowMs    当前时间（毫秒）
     */
    public void verifyOnly(String secret, String method, String path,
                           AppAuthHeaders headers, byte[] rawBody, long nowMs) {
        verifier.validateTimestamp(headers.timestamp(), nowMs);
        String canonical = verifier.canonicalString(method, path, headers, rawBody);
        verifier.verify(secret, canonical, headers.signature());
    }

    /**
     * 原子消耗 nonce；重放返回 40104，容量满返回 42901。
     *
     * @param appId 应用标识
     * @param nonce 请求 nonce
     */
    public void consumeNonce(String appId, String nonce) {
        NonceStore.ConsumeResult result = nonceStore.tryConsume(appId, nonce);
        if (result == NonceStore.ConsumeResult.REPLAYED) {
            throw new ApiException(ErrorCode.NONCE_REPLAYED);
        }
        if (result == NonceStore.ConsumeResult.CAPACITY_EXCEEDED) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "nonce 容量已满");
        }
    }
}
