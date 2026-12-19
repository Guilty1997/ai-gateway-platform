package com.aigw.gateway.core.model;

/** 模型返回的一次工具调用（id/name/arguments）。 */
public record ToolCallSpec(String id, String name, String arguments) {
}
