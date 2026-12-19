package com.aigw.gateway.core.model;

import com.aigw.gateway.core.error.ErrorInfo;

import java.util.List;

/** 工具循环的最终产出（成功或失败终态）。 */
public record LoopOutcome(
        boolean success,
        String content,
        List<ToolCallSpec> toolCalls,
        String finishReason,
        Usage usage,
        int toolRounds,
        List<ChatMessage> currentTurn,
        ErrorInfo error
) {
    public LoopOutcome {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        currentTurn = currentTurn == null ? List.of() : List.copyOf(currentTurn);
    }
}
