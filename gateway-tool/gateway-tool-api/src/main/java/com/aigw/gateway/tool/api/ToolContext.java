package com.aigw.gateway.tool.api;

/**
 * 工具方法可声明的上下文参数（任意位置、最多一个；不进入工具 schema）。
 * 模型无法伪造这些值，工具实现方可基于它进行业务级鉴权与参数范围约束。
 */
public record ToolContext(String appId, String openId, String requestId,
                          String conversationId, String invocationId, String callId) {
}
