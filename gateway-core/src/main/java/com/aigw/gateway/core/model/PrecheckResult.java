package com.aigw.gateway.core.model;

/** 预检产出（不含 PermitHandle：并发许可只通过 request attribute 声明式转移，见设计 §5.4）。 */
public record PrecheckResult(
        String appId,
        String openId,
        long agentId,
        String requestId,
        boolean stream,
        boolean includeToolEvents,
        String requestHash,
        String sourceIp
) {
}
