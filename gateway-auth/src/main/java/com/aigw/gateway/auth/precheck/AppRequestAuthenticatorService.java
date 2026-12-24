package com.aigw.gateway.auth.precheck;

import com.aigw.gateway.auth.ip.AppIpWhitelistMatcher;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.auth.signature.ChatRequestAuthenticator;
import com.aigw.gateway.auth.signature.SignatureVerifier;
import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.core.port.RateLimitService;
import com.aigw.gateway.core.port.out.AppRepository;
import org.springframework.stereotype.Service;

/**
 * 业务签名请求的公共认证服务：IP 限流 → app 查询 → 验签 → 白名单。
 *
 * <p>签名校验与 nonce 消耗拆成两个阶段，调用方在完成用户/Agent 授权和限流后再消耗 nonce。
 */
@Service
public final class AppRequestAuthenticatorService {

    private static final String AAD_APP_SECRET = "app.secret_enc";

    /** 验签成功后的可信应用上下文；nonce 尚未消耗。 */
    public record AuthenticatedApp(String appId, String openId, String userAuthMode, String nonce) {
    }

    private final GatewayProperties properties;
    private final AppRepository apps;
    private final CryptoService crypto;
    private final RateLimitService rateLimiter;
    private final SignatureVerifier verifier;
    private final ChatRequestAuthenticator authenticator;

    public AppRequestAuthenticatorService(GatewayProperties properties, AppRepository apps, CryptoService crypto,
                                          RateLimitService rateLimiter, SignatureVerifier verifier,
                                          ChatRequestAuthenticator authenticator) {
        this.properties = properties;
        this.apps = apps;
        this.crypto = crypto;
        this.rateLimiter = rateLimiter;
        this.verifier = verifier;
        this.authenticator = authenticator;
    }

    /**
     * 校验应用签名与 IP 白名单，但不消耗 nonce。
     *
     * @param sourceIp 归一化后的来源 IP
     * @param headers 认证头
     * @param method HTTP 方法
     * @param path 原始请求路径
     * @param rawBody 原始请求体
     * @param nowMs 当前时间（毫秒）
     * @param scope 限流作用域前缀
     * @return 可信应用上下文
     */
    public AuthenticatedApp authenticate(String sourceIp, AppAuthHeaders headers, String method, String path,
                                         byte[] rawBody, long nowMs, String scope) {
        if (!rateLimiter.tryAcquire(scope + ":ip:" + sourceIp,
                properties.getRateLimit().getUnauthIpQps())) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        verifier.validateHeaders(headers);
        AppRecord app = apps.findByAppId(headers.appId())
                .orElseThrow(() -> new ApiException(ErrorCode.APP_UNAUTHORIZED));
        if (!app.enabled()) {
            throw new ApiException(ErrorCode.APP_UNAUTHORIZED);
        }
        String secret = crypto.decrypt(app.secretEnc(), AAD_APP_SECRET);
        authenticator.verifyOnly(secret, method, path, headers, rawBody, nowMs);
        AppIpWhitelistMatcher.requireAllowed(app.ipWhitelist(), sourceIp);
        return new AuthenticatedApp(app.appId(), headers.userId(), app.userAuthMode(), headers.nonce());
    }

    /**
     * 校验并消耗按应用维度的限流配额。
     *
     * @param scope 限流作用域前缀
     * @param appId 应用标识
     */
    public void enforceAppRateLimit(String scope, String appId) {
        if (!rateLimiter.tryAcquire(scope + ":app:" + appId, properties.getRateLimit().getAppQps())) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
    }

    /**
     * 原子消耗 nonce；应在用户/Agent 授权完成后调用。
     *
     * @param auth 可信应用上下文
     */
    public void consumeNonce(AuthenticatedApp auth) {
        authenticator.consumeNonce(auth.appId(), auth.nonce());
    }
}
