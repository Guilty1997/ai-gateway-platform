package com.aigw.gateway.auth.precheck;

import com.aigw.gateway.auth.ip.IpRange;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.auth.signature.ChatRequestAuthenticator;
import com.aigw.gateway.auth.signature.SignatureVerifier;
import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.id.IdGenerator;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.ChatRequest;
import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.model.PrecheckResult;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.core.port.RateLimitService;
import com.aigw.gateway.core.port.out.AgentRepository;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.ModelConfigRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 业务请求预检领域服务（预检 9 步，详细设计 §6.2 / 需求 5.1）。
 *
 * <p>分两阶段：{@link #authenticate} 完成不依赖 body 语义的步骤（IP 限流、头格式、应用、
 * 时间戳、验签、白名单）；{@link #precheck} 在验签通过后解析 body，完成字段语义、
 * agent/model/授权、应用限流、requestId/requestHash。P1 最小闭环不含流式并发许可（P2 接入）。
 */
public final class ChatPrecheckService {

    private static final String AAD_APP_SECRET = "app.secret_enc";
    private static final int MAX_MESSAGE_CHARS = 32_000;

    /** 认证阶段产出（验签通过后的应用上下文）。 */
    public record AuthenticatedApp(String appId, String openId) {
    }

    private final GatewayProperties properties;
    private final AppRepository apps;
    private final AgentRepository agents;
    private final ModelConfigRepository models;
    private final CryptoService crypto;
    private final RateLimitService rateLimiter;
    private final SignatureVerifier verifier;
    private final ChatRequestAuthenticator authenticator;
    private final IdGenerator idGenerator;
    private final ConcurrentMap<String, CachedWhitelist> whitelistCache = new ConcurrentHashMap<>();

    public ChatPrecheckService(GatewayProperties properties, AppRepository apps, AgentRepository agents,
                               ModelConfigRepository models, CryptoService crypto, RateLimitService rateLimiter,
                               SignatureVerifier verifier, ChatRequestAuthenticator authenticator,
                               IdGenerator idGenerator) {
        this.properties = properties;
        this.apps = apps;
        this.agents = agents;
        this.models = models;
        this.crypto = crypto;
        this.rateLimiter = rateLimiter;
        this.verifier = verifier;
        this.authenticator = authenticator;
        this.idGenerator = idGenerator;
    }

    /**
     * 认证阶段（预检第 1–6 步）：IP 限流、头格式、应用查询、时间戳、验签、IP 白名单。
     * 不解析 body 语义，签名校验覆盖传入的原始字节。
     */
    public AuthenticatedApp authenticate(String sourceIp, AppAuthHeaders headers, String method, String path,
                                         byte[] rawBody, long nowMs) {
        if (!rateLimiter.tryAcquire("chat:ip:" + sourceIp, properties.getRateLimit().getUnauthIpQps())) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        verifier.validateHeaders(headers);
        AppRecord app = apps.findByAppId(headers.appId())
                .orElseThrow(() -> new ApiException(ErrorCode.APP_UNAUTHORIZED));
        if (!app.enabled()) {
            throw new ApiException(ErrorCode.APP_UNAUTHORIZED);
        }
        String secret = crypto.decrypt(app.secretEnc(), AAD_APP_SECRET);
        authenticator.authenticateVerifiedHeaders(secret, method, path, headers, rawBody, nowMs);
        if (!app.ipWhitelist().isEmpty() && !matchesWhitelist(app, sourceIp)) {
            throw new ApiException(ErrorCode.IP_NOT_ALLOWED);
        }
        return new AuthenticatedApp(app.appId(), headers.userId());
    }

    /**
     * 语义阶段（预检第 7–10 步）：字段语义、agent/model 状态、授权、应用限流、
     * requestId/requestHash。nonce 已在认证阶段消耗（验签通过后，见 §6.2 注）。
     */
    public PrecheckResult precheck(AuthenticatedApp auth, ChatRequest request) {
        long agentId = validateAgentId(request.agentId());
        validateMessage(request.message());
        if (!agents.isAuthorized(auth.appId(), agentId)) {
            throw new ApiException(ErrorCode.AGENT_FORBIDDEN);
        }
        var agent = agents.findById(agentId).orElseThrow(() -> new ApiException(ErrorCode.AGENT_NOT_FOUND));
        if (!agent.enabled()) {
            throw new ApiException(ErrorCode.AGENT_NOT_FOUND);
        }
        ModelConfigRecord model = models.findById(agent.modelId())
                .orElseThrow(() -> new ApiException(ErrorCode.MODEL_ERROR, "模型不可用"));
        if (!model.available()) {
            throw new ApiException(ErrorCode.MODEL_ERROR, "模型已禁用");
        }
        if (!rateLimiter.tryAcquire("chat:app:" + auth.appId(), properties.getRateLimit().getAppQps())) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        String requestId = request.requestId() != null && !request.requestId().isBlank()
                ? request.requestId() : idGenerator.requestId();
        String requestHash = requestHash(request, auth.openId(), agentId);
        return new PrecheckResult(auth.appId(), auth.openId(), agentId, requestId,
                request.streamEnabled(), request.toolEventsEnabled(), requestHash, null);
    }

    private static long validateAgentId(String raw) {
        if (raw == null || !raw.matches("^\\d+$")) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "agentId 必须为正整数字符串");
        }
        long value;
        try {
            value = Long.parseLong(raw);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "agentId 超出范围");
        }
        if (value <= 0) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "agentId 必须为正整数");
        }
        return value;
    }

    private static void validateMessage(String message) {
        if (message == null || message.isEmpty() || message.length() > MAX_MESSAGE_CHARS) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "message 不能为空且长度不超过 32000");
        }
    }

    /** 按 app 缓存 CIDR 预解析结果；白名单变更时 key 不同自动替换缓存项。 */
    private boolean matchesWhitelist(AppRecord app, String sourceIp) {
        String key = String.join(",", app.ipWhitelist());
        CachedWhitelist cached = whitelistCache.compute(app.appId(), (appId, existing) ->
                existing != null && existing.key().equals(key)
                        ? existing : CachedWhitelist.parse(key, app.ipWhitelist()));
        for (IpRange range : cached.ranges()) {
            if (range.contains(sourceIp)) {
                return true;
            }
        }
        return false;
    }

    private record CachedWhitelist(String key, List<IpRange> ranges) {
        static CachedWhitelist parse(String key, List<String> entries) {
            return new CachedWhitelist(key, entries.stream().map(IpRange::parse).toList());
        }
    }

    /** request_hash：规范化字段按固定顺序拼接后 SHA-256（需求 5.2.1）。 */
    private static String requestHash(ChatRequest request, String openId, long agentId) {
        String normalized = String.join("|",
                openId,
                String.valueOf(agentId),
                request.conversationId() == null ? "" : request.conversationId(),
                request.message(),
                String.valueOf(request.streamEnabled()),
                String.valueOf(request.toolEventsEnabled()));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
