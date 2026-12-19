package com.aigw.gateway.core.model;

/**
 * 预检产出。并发许可不放进预检结果，只通过 request attribute 声明式转移，
 * 避免执行段跨层持有并重复释放许可。
 */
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
