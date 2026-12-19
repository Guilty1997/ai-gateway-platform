package com.aigw.gateway.core.model;

import java.util.List;

/** 运行时组装好的 Agent 视图（每次请求重新读取 DB 配置，禁用/变更实时生效）。 */
public record AgentRuntime(
        long agentId,
        String name,
        String systemPrompt,
        long modelId,
        ModelConfigSnapshot modelConfigSnapshot,
        boolean memoryEnabled,
        int maxToolRounds,
        int maxHistoryMessages,
        int maxHistoryTokens,
        List<ToolDefinition> tools
) {
    public AgentRuntime {
        tools = tools == null ? List.of() : List.copyOf(tools);
    }
}
