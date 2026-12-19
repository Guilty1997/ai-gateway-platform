package com.aigw.gateway.core.model;

import java.util.List;

/** 单次模型调用请求（每轮由编排层构造；工具定义只含 schema）。 */
public record ModelRequest(
        String modelName,
        List<ChatMessage> messages,
        List<ToolDefinition> tools,
        int maxOutputTokens,
        int timeoutMs,
        boolean includeUsage
) {
    public ModelRequest {
        messages = messages == null ? List.of() : List.copyOf(messages);
        tools = tools == null ? List.of() : List.copyOf(tools);
    }
}
