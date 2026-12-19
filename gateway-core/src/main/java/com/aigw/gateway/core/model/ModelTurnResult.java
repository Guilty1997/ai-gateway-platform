package com.aigw.gateway.core.model;

import java.util.List;

/** 单轮模型调用的聚合结果。 */
public record ModelTurnResult(String content, List<ToolCallSpec> toolCalls, String finishReason, Usage usage) {

    public ModelTurnResult {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
