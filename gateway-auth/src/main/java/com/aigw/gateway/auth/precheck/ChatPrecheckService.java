package com.aigw.gateway.auth.precheck;

import com.aigw.gateway.auth.app.AppUserAdmissionService;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.id.IdGenerator;
import com.aigw.gateway.core.model.ChatRequest;
import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.model.PrecheckResult;
import com.aigw.gateway.core.port.out.AgentRepository;
import com.aigw.gateway.core.port.out.ModelConfigRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 业务请求预检领域服务：认证阶段不依赖 body 语义，语义阶段在验签通过后才解析 body。
 *
 * <p>{@link #authenticate} 完成 IP 限流、头格式、应用查询、时间戳、验签、白名单；
 * {@link #precheck} 完成 app_user 准入、agent/model/授权、应用限流、nonce 消耗与 requestId/requestHash。
 */
public final class ChatPrecheckService {

    private static final int MAX_MESSAGE_CHARS = 32_000;

    private final AppRequestAuthenticatorService appAuth;
    private final AppUserAdmissionService admission;
    private final AgentRepository agents;
    private final ModelConfigRepository models;
    private final IdGenerator idGenerator;

    public ChatPrecheckService(AppRequestAuthenticatorService appAuth, AppUserAdmissionService admission,
                               AgentRepository agents, ModelConfigRepository models, IdGenerator idGenerator) {
        this.appAuth = appAuth;
        this.admission = admission;
        this.agents = agents;
        this.models = models;
        this.idGenerator = idGenerator;
    }

    /**
     * 认证阶段：IP 限流、头格式、应用查询、时间戳、验签、IP 白名单；不消耗 nonce。
     *
     * @return 验签通过后的应用上下文
     */
    public AppRequestAuthenticatorService.AuthenticatedApp authenticate(
            String sourceIp, AppAuthHeaders headers, String method, String path, byte[] rawBody, long nowMs) {
        return appAuth.authenticate(sourceIp, headers, method, path, rawBody, nowMs, "chat");
    }

    /**
     * 语义阶段：app_user 准入 → agent/model 状态 → 应用授权 → 限流 → nonce 消耗。
     */
    public PrecheckResult precheck(AppRequestAuthenticatorService.AuthenticatedApp auth, ChatRequest request) {
        long agentId = validateAgentId(request.agentId());
        validateMessage(request.message());
        admission.check(auth.appId(), auth.openId(), auth.userAuthMode());
        var agent = agents.findById(agentId).orElseThrow(() -> new ApiException(ErrorCode.AGENT_NOT_FOUND));
        if (!agent.enabled()) {
            throw new ApiException(ErrorCode.AGENT_NOT_FOUND);
        }
        ModelConfigRecord model = models.findById(agent.modelId())
                .orElseThrow(() -> new ApiException(ErrorCode.MODEL_ERROR, "模型不可用"));
        if (!model.available()) {
            throw new ApiException(ErrorCode.MODEL_ERROR, "模型已禁用");
        }
        if (!agents.isAuthorized(auth.appId(), agentId)) {
            throw new ApiException(ErrorCode.AGENT_FORBIDDEN);
        }
        appAuth.enforceAppRateLimit("chat", auth.appId());
        appAuth.consumeNonce(auth);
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

    /** request_hash：规范化字段按固定顺序拼接后 SHA-256，用于幂等请求内容比对。 */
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
