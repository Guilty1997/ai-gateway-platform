package com.aigw.gateway.infra.cache;

import com.aigw.gateway.core.port.RateLimitService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/** 进程内滑动窗口限流（Caffeine，首版单实例；多实例换 Redis 实现，端口不变）。 */
public final class CaffeineRateLimitService implements RateLimitService {

    private static final int WINDOW_SECONDS = 1;

    private final Cache<String, AtomicInteger> counters;

    public CaffeineRateLimitService() {
        this.counters = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(WINDOW_SECONDS))
                .maximumSize(100_000L)
                .build();
    }

    @Override
    public boolean tryAcquire(String key, int permitsPerSecond) {
        if (permitsPerSecond <= 0) {
            return false;
        }
        while (true) {
            AtomicInteger counter = counters.get(key, k -> new AtomicInteger());
            int current = counter.get();
            if (current >= permitsPerSecond) {
                return false;
            }
            if (counter.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    /** 定时清理（补偿过期项）。 */
    public void cleanUp() {
        counters.cleanUp();
    }

    public long estimatedSize() {
        return counters.estimatedSize();
    }
}
