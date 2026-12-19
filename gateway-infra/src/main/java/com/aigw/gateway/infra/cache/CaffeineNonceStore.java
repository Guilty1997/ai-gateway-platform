package com.aigw.gateway.infra.cache;

import com.aigw.gateway.core.port.NonceStore;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * nonce 原子消耗：Caffeine 仅按 TTL 过期，绝不设 maximumSize；
 * 容量由信号量唯一把控，超限 fail-closed（宁可拒绝也不过期淘汰在途 nonce）。
 * 并发同 nonce 只有一个成功。
 */
public final class CaffeineNonceStore implements NonceStore {

    private static final class NonceEntry {
        final AtomicBoolean released = new AtomicBoolean();

        void release(Semaphore permits) {
            if (released.compareAndSet(false, true)) {
                permits.release();
            }
        }
    }

    private final Cache<String, NonceEntry> cache;
    private final Semaphore permits;

    public CaffeineNonceStore(int ttlSeconds, int capacity) {
        this(ttlSeconds, capacity, Clock.systemUTC());
    }

    public CaffeineNonceStore(int ttlSeconds, int capacity, Clock clock) {
        this.permits = new Semaphore(capacity);
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(ttlSeconds))
                .ticker(() -> clock.millis() * 1_000_000L)
                .removalListener((String key, NonceEntry entry,
                                  com.github.benmanes.caffeine.cache.RemovalCause cause) -> {
                    if (entry != null) {
                        entry.release(permits);
                    }
                })
                .build();
    }

    @Override
    public ConsumeResult tryConsume(String appId, String nonce) {
        String key = appId + "|" + nonce;
        if (cache.getIfPresent(key) != null) {
            return ConsumeResult.REPLAYED;
        }
        if (!permits.tryAcquire()) {
            return ConsumeResult.CAPACITY_EXCEEDED;
        }
        try {
            NonceEntry entry = new NonceEntry();
            NonceEntry previous = cache.asMap().putIfAbsent(key, entry);
            if (previous != null) {
                entry.release(permits); // 归还刚 acquired 的许可
                return ConsumeResult.REPLAYED;
            }
            return ConsumeResult.ACCEPTED;
        } catch (RuntimeException e) {
            permits.release();
            throw e;
        }
    }

    /** 定时清理过期项（补偿 removalListener 的异步延迟），返回清理数。 */
    public long cleanUp() {
        long before = cache.estimatedSize();
        cache.cleanUp();
        return before - cache.estimatedSize();
    }

    public long estimatedSize() {
        return cache.estimatedSize();
    }

    public int availablePermits() {
        return permits.availablePermits();
    }
}
