package com.aigw.gateway.core.model;

import java.util.List;

/** agent 表行投影（未软删除）。 */
public record AgentConfig(
        long id,
        String name,
        String systemPrompt,
        long modelId,
        List<Long> toolIds,
        boolean memoryEnabled,
        String status,
        int maxToolRounds,
        int maxHistoryMessages,
        int maxHistoryTokens
) {
    public AgentConfig {
        toolIds = toolIds == null ? List.of() : List.copyOf(toolIds);
    }

    public boolean enabled() {
        return "ENABLED".equals(status);
    }
}
