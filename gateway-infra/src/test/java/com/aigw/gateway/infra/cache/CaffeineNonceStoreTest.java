package com.aigw.gateway.infra.cache;

import com.aigw.gateway.core.port.NonceStore;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaffeineNonceStoreTest {

    @Test
    void sameNonceOnlyAcceptedOnce() {
        CaffeineNonceStore store = new CaffeineNonceStore(360, 100);
        assertEquals(NonceStore.ConsumeResult.ACCEPTED, store.tryConsume("app1", "nonce-one"));
        assertEquals(NonceStore.ConsumeResult.REPLAYED, store.tryConsume("app1", "nonce-one"));
        assertEquals(NonceStore.ConsumeResult.ACCEPTED, store.tryConsume("app2", "nonce-one"));
        assertEquals(2, store.estimatedSize());
        assertEquals(98, store.availablePermits());
    }

    @Test
    void capacityExceededIsFailClosed() {
        CaffeineNonceStore store = new CaffeineNonceStore(360, 2);
        assertEquals(NonceStore.ConsumeResult.ACCEPTED, store.tryConsume("app1", "n1"));
        assertEquals(NonceStore.ConsumeResult.ACCEPTED, store.tryConsume("app1", "n2"));
        assertEquals(NonceStore.ConsumeResult.CAPACITY_EXCEEDED, store.tryConsume("app1", "n3"));
    }

    @Test
    void concurrentSameNonceOnlyOneWins() throws Exception {
        CaffeineNonceStore store = new CaffeineNonceStore(360, 100);
        int threads = 16;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger accepted = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            new Thread(() -> {
                try {
                    start.await();
                    if (store.tryConsume("app1", "race") == NonceStore.ConsumeResult.ACCEPTED) {
                        accepted.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        done.await();
        assertEquals(1, accepted.get());
        assertEquals(99, store.availablePermits());
    }

    @Test
    void expiryReturnsPermitAndAllowsReuse() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        AtomicInteger now = new AtomicInteger((int) (start.toEpochMilli()));
        Clock clock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return Instant.ofEpochMilli(now.get()); }
            @Override public long millis() { return now.get(); }
        };
        CaffeineNonceStore store = new CaffeineNonceStore(1, 10, clock);
        assertEquals(NonceStore.ConsumeResult.ACCEPTED, store.tryConsume("app1", "n1"));
        assertEquals(NonceStore.ConsumeResult.REPLAYED, store.tryConsume("app1", "n1"));
        now.addAndGet(2_000); // 超过 1s TTL
        store.cleanUp();
        assertTrue(store.estimatedSize() <= 1);
        assertEquals(NonceStore.ConsumeResult.ACCEPTED, store.tryConsume("app1", "n1"));
    }
}
