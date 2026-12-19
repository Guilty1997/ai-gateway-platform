package com.aigw.gateway.boot.web.api.dto;

/**
 * POST /api/ai/chat 非流式响应契约（P1 冻结；后续阶段只增不改，见详细设计 §10.7）。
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
    public record UsageDto(int tokenIn, int tokenOut, boolean estimated) {
    }
}
