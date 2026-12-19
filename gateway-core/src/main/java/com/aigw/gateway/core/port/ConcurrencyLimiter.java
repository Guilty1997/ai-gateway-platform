package com.aigw.gateway.core.port;

import com.aigw.gateway.core.spi.PermitHandle;

/** 全局 SSE 并发限流端口（实现位于 gateway-infra.cache.SemaphoreConcurrencyLimiter）。 */
public interface ConcurrencyLimiter {

    /** 获取一个并发许可；无可用许可时返回 null（调用方映射 42901）。 */
    PermitHandle tryAcquire();

    int availablePermits();
}
