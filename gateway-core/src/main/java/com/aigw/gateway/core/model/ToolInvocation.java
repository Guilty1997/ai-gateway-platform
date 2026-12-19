package com.aigw.gateway.core.model;

import tools.jackson.databind.JsonNode;

/** 一次工具调用（callSeq 为 invocation 内从 1 递增的审计序号，含 INVALID/REJECTED）。 */
public record ToolInvocation(String invocationId, int callSeq, String callId, String toolName, JsonNode arguments) {
}
