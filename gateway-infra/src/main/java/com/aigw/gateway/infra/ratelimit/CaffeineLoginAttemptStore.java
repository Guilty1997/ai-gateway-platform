package com.aigw.gateway.infra.ratelimit;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.port.LoginAttemptStore;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 登录失败计数（Caffeine，进程内）。key = ip|username，达到阈值后锁定
 * {@code gateway.rate-limit.login-lock-minutes} 分钟（每次失败刷新过期时间），到期自动解锁。
 * 单实例内存语义：多实例部署需换分布式实现，否则各实例独立计数会放宽锁定阈值。
 */
@Component
public class CaffeineLoginAttemptStore implements LoginAttemptStore {

    private static final long MAX_ENTRIES = 50_000L;

    private final Cache<String, AtomicInteger> failures;
    private final int maxFailures;

    public CaffeineLoginAttemptStore(GatewayProperties properties) {
        this.maxFailures = properties.getRateLimit().getLoginFailMax();
        this.failures = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(properties.getRateLimit().getLoginLockMinutes()))
                .maximumSize(MAX_ENTRIES)
                .build();
    }

    @Override
    public int recordFailure(String key) {
        AtomicInteger counter = failures.get(key, k -> new AtomicInteger());
        int count = counter.incrementAndGet();
        // 写回以刷新 expireAfterWrite：锁定窗口从最近一次失败起算完整时长
        failures.put(key, counter);
        return count;
    }

    @Override
    public boolean isLocked(String key) {
        AtomicInteger counter = failures.getIfPresent(key);
        return counter != null && counter.get() >= maxFailures;
    }

    @Override
    public void clear(String key) {
        failures.invalidate(key);
    }
}
