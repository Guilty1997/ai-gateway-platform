package com.aigw.gateway.core.model;

/**
 * invoke_log 最小写入投影（P1：非流式最小闭环；P2+ 扩展 tool_rounds 等字段）。
 *
 * <p>约定：{@code modelId = 0} 表示失败发生在解析出模型之前（如 Agent 不存在或
 * 模型不可用），属哨兵值，不是有效模型主键。
 */
public record InvokeLogEntry(
        String invocationId,
        String appId,
        String openId,
        long agentId,
        long modelId,
        String requestId,
        int tokenIn,
        int tokenOut,
        boolean tokenEstimated,
        String tokenEstimatorVersion,
        long latencyMs,
        String status,
        String errorCode,
        String errorMsg
) {
}
