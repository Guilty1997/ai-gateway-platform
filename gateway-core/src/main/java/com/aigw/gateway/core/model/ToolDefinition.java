package com.aigw.gateway.core.model;

import tools.jackson.databind.JsonNode;

/** 下发给模型的工具定义（仅 schema，不含可执行回调）。 */
public record ToolDefinition(String name, String description, JsonNode parameters) {
}
