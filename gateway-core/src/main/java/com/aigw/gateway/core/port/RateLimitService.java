package com.aigw.gateway.core.port;

/** 限流端口（首版 Caffeine；多实例前换 Redis 实现，接口不变）。 */
public interface RateLimitService {

    boolean tryAcquire(String key, int permitsPerSecond);
}
