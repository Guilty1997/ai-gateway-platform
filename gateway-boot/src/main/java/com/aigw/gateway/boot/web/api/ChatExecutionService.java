package com.aigw.gateway.boot.web.api;

import com.aigw.gateway.boot.web.api.dto.ChatResponseDto;
import com.aigw.gateway.core.client.ClientLease;
import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.id.IdGenerator;
import com.aigw.gateway.core.model.AgentConfig;
import com.aigw.gateway.core.model.ChatMessage;
import com.aigw.gateway.core.model.InvokeLogEntry;
import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.model.ModelRequest;
import com.aigw.gateway.core.model.ModelTurnResult;
import com.aigw.gateway.core.model.PrecheckResult;
import com.aigw.gateway.core.model.Usage;
import com.aigw.gateway.core.port.out.AgentRepository;
import com.aigw.gateway.core.port.out.InvokeLogRepository;
import com.aigw.gateway.core.port.out.ModelConfigRepository;
import com.aigw.gateway.core.spi.TokenEstimator;
import com.aigw.gateway.model.budget.ContextBudgetService;
import com.aigw.gateway.model.registry.ModelClientRegistry;
import com.aigw.gateway.model.snapshot.ModelConfigSnapshotResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * P1 非流式最小闭环编排（无工具、无记忆）：查 agent → 固化配置快照 →
 * 取租约 → 预算校验 → 调模型 → 写 invoke_log → 释放租约。
 * P2 将迁移到 gateway-chat-runtime 的两段式编排。
 *
 * <p>模型入参直接使用 {@link ContextBudgetService.Budget#messages()}
 * （含系统提示词与当前轮）。
 */
public final class ChatExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ChatExecutionService.class);
    private static final int MAX_OUTPUT_TOKENS = 4_096;
    private static final String ESTIMATOR_VERSION_ALL_USAGE = "approx-v1";

    private final AgentRepository agents;
    private final ModelConfigRepository models;
    private final ModelConfigSnapshotResolver snapshotResolver;
    private final ModelClientRegistry registry;
    private final ContextBudgetService budgetService;
    private final TokenEstimator estimator;
    private final InvokeLogRepository invokeLogs;
    private final IdGenerator idGenerator;

    public ChatExecutionService(AgentRepository agents, ModelConfigRepository models,
                                ModelConfigSnapshotResolver snapshotResolver, ModelClientRegistry registry,
                                ContextBudgetService budgetService, TokenEstimator estimator,
                                InvokeLogRepository invokeLogs, IdGenerator idGenerator) {
        this.agents = agents;
        this.models = models;
        this.snapshotResolver = snapshotResolver;
        this.registry = registry;
        this.budgetService = budgetService;
        this.estimator = estimator;
        this.invokeLogs = invokeLogs;
        this.idGenerator = idGenerator;
    }

    /**
     * 执行非流式调用并返回契约响应。
     *
     * <p>失败抛 {@link ApiException}（50001），由 ControllerAdvice 统一输出 JSON。
     */
    public ChatResponseDto executeSync(PrecheckResult pre, String message) {
        long startNanos = System.nanoTime();
        String invocationId = idGenerator.invocationId();
        ClientLease lease = null;
        long modelId = 0L;
        try {
            AgentConfig agent = agents.findById(pre.agentId())
                    .orElseThrow(() -> new ApiException(ErrorCode.AGENT_NOT_FOUND));
            modelId = agent.modelId();
            ModelConfigRecord record = models.findById(agent.modelId())
                    .orElseThrow(() -> new ApiException(ErrorCode.MODEL_ERROR, "模型不可用"));
            ModelConfigSnapshot snapshot = snapshotResolver.resolve(record);
            modelId = snapshot.modelId();
            lease = registry.acquire(snapshot.modelId(), snapshot);
            ModelClient client = registry.clientOf(lease);

            List<ChatMessage> messages = List.of(ChatMessage.user(message));
            ContextBudgetService.Budget budget = budgetService.compute(
                    agent.systemPrompt(), List.of(), messages, List.of(), snapshot);

            ModelRequest request = new ModelRequest(snapshot.modelName(), budget.messages(), List.of(),
                    MAX_OUTPUT_TOKENS, (int) snapshot.timeoutMs(), true);
            ModelTurnResult result = client.complete(request, lease);

            Usage usage = result.usage();
            boolean estimated = usage == null;
            if (estimated) {
                int in = estimator.estimateMessages(budget.messages().stream()
                        .map(m -> m.content() == null ? "" : m.content()).toList());
                int out = estimator.estimate(result.content());
                usage = Usage.of(in, out);
            }
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
            invokeLogs.insert(new InvokeLogEntry(
                    invocationId, pre.appId(), pre.openId(), pre.agentId(), modelId,
                    pre.requestId(), usage.promptTokens(), usage.completionTokens(), estimated,
                    ESTIMATOR_VERSION_ALL_USAGE, latencyMs, "SUCCESS", null, null));

            return new ChatResponseDto(pre.requestId(), invocationId, null, null, null,
                    result.content(), result.finishReason(),
                    new ChatResponseDto.UsageDto(usage.promptTokens(), usage.completionTokens(), estimated));
        } catch (ApiException e) {
            writeFailure(invocationId, pre, modelId, e.code().code(), truncate(e.getMessage()), startNanos);
            throw e;
        } catch (RuntimeException e) {
            log.error("model call failed requestId={} invocationId={}", pre.requestId(), invocationId, e);
            writeFailure(invocationId, pre, modelId, "50001", "模型调用失败", startNanos);
            throw new ApiException(ErrorCode.MODEL_ERROR, "模型调用失败");
        } finally {
            if (lease != null) {
                lease.close();
            }
        }
    }

    /**
     * 失败日志：modelId 为失败前已解析出的模型 ID；
     * 解析前失败写 0 哨兵（见 {@link InvokeLogEntry}）。
     */
    private void writeFailure(String invocationId, PrecheckResult pre, long modelId, String errorCode,
                              String errorMsg, long startNanos) {
        try {
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
            invokeLogs.insert(new InvokeLogEntry(
                    invocationId, pre.appId(), pre.openId(), pre.agentId(), modelId,
                    pre.requestId(), 0, 0, false, null, latencyMs,
                    "FAILED", errorCode, errorMsg));
        } catch (RuntimeException writeError) {
            log.error("write invoke_log failed invocationId={}", invocationId, writeError);
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 512 ? value : value.substring(0, 512);
    }
}
