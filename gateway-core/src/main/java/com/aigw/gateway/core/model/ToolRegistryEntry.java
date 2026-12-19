package com.aigw.gateway.core.model;

import tools.jackson.databind.JsonNode;

/** tool_registry 表行投影。 */
public record ToolRegistryEntry(
        String toolName,
        String description,
        String methodSignature,
        JsonNode paramSchema,
        String beanName,
        String methodName,
        boolean available,
        boolean enabled
) {
    public boolean usable() {
        return available && enabled;
    }
}
