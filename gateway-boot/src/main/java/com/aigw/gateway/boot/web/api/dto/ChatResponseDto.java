package com.aigw.gateway.boot.web.api.dto;

/**
 * POST /api/ai/chat 非流式响应契约（外部对接依赖，字段只增不改）。
 *
 * <p>P1 最小闭环不含会话/记忆/工具：{@code conversationId}、{@code userMessageId}、
 * {@code assistantMessageId} 为 null，{@code toolCalls} 字段省略。
 */
public record ChatResponseDto(
        String requestId,
        String invocationId,
        String conversationId,
        String userMessageId,
        String assistantMessageId,
        String content,
        String finishReason,
        UsageDto usage
) {
    /** token 用量；estimated 为 true 表示数值来自近似估算而非模型返回。 */
    public record UsageDto(int tokenIn, int tokenOut, boolean estimated) {
    }
}
