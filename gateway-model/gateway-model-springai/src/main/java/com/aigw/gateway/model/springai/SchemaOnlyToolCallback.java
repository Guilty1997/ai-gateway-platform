package com.aigw.gateway.model.springai;

import com.aigw.gateway.core.model.ToolDefinition;
import com.aigw.gateway.core.json.JsonSupport;
import org.springframework.ai.tool.ToolCallback;

/**
 * 只下发 schema 的占位 ToolCallback：平台借用 Spring AI 的 ToolCallback 载体传递 JSON Schema，
 * 但 call 永不执行——工具统一由平台执行，避免模型侧执行链绕过统一鉴权与审计。
 */
final class SchemaOnlyToolCallback implements ToolCallback {

    private final ToolDefinition definition;

    SchemaOnlyToolCallback(ToolDefinition definition) {
        this.definition = definition;
    }

    @Override
    public org.springframework.ai.tool.definition.ToolDefinition getToolDefinition() {
        return org.springframework.ai.tool.definition.ToolDefinition.builder()
                .name(definition.name())
                .description(definition.description() == null ? "" : definition.description())
                .inputSchema(JsonSupport.writeString(definition.parameters()))
                .build();
    }

    @Override
    public String call(String toolInput) {
        throw new UnsupportedOperationException("工具由平台执行，模型侧 ToolCallback 不得被调用");
    }
}
