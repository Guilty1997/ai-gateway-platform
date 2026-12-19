package com.aigw.gateway.model.registry;

import com.aigw.gateway.core.client.ClientLease;
import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.client.ModelClientFactory;
import com.aigw.gateway.core.client.ModelStream;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.model.ModelRequest;
import com.aigw.gateway.core.model.ModelTurnResult;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelClientRegistryTest {

    private static final class FakeClient implements ModelClient {
        final AtomicInteger closes = new AtomicInteger();
        private final String version;

        FakeClient(String version) {
            this.version = version;
        }

        @Override public ModelStream stream(ModelRequest request, ClientLease lease) { return null; }
        @Override public ModelTurnResult complete(ModelRequest request, ClientLease lease) { return null; }
        @Override public String configVersion() { return version; }
        @Override public void close() { closes.incrementAndGet(); }
    }

    private static ModelConfigSnapshot cfg(String version) {
        return new ModelConfigSnapshot(1L, "openai", "http://x", "k", "m",
                60_000L, 5_000L, 128_000, 4_096, version);
    }

    @Test
    void sameVersionReusesClientAndLeasesAreTracked() {
        AtomicInteger created = new AtomicInteger();
        ModelClientFactory factory = snapshot -> {
            created.incrementAndGet();
            return new FakeClient(snapshot.version());
        };
        ModelClientRegistry registry = new ModelClientRegistry(factory, Duration.ofHours(1));

        ClientLease l1 = registry.acquire(1L, cfg("v1"));
        ClientLease l2 = registry.acquire(1L, cfg("v1"));
        assertEquals(1, created.get());
        assertEquals(1, registry.size());
        assertSame(registry.clientOf(l1), registry.clientOf(l2));

        l1.close();
        assertEquals(1, registry.size()); // 仍有租约
        l2.close();
        assertEquals(1, registry.size()); // 非 retired 客户端在租约归零后继续保留复用
    }

    @Test
    void configChangeRetiresOldClientAndClosesWhenLeasesDrop() {
        AtomicInteger created = new AtomicInteger();
        FakeClient[] clients = new FakeClient[2];
        ModelClientFactory factory = snapshot -> {
            int index = created.getAndIncrement();
            clients[index] = new FakeClient(snapshot.version());
            return clients[index];
        };
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        ModelClientRegistry registry = new ModelClientRegistry(factory,
                Clock.fixed(now, ZoneOffset.UTC), Duration.ofSeconds(60));

        ClientLease oldLease = registry.acquire(1L, cfg("v1"));
        FakeClient oldClient = (FakeClient) registry.clientOf(oldLease);
        registry.onConfigChanged(1L, "1:v2");

        ClientLease newLease = registry.acquire(1L, cfg("v2"));
        assertEquals(2, created.get());
        assertEquals(0, oldClient.closes.get()); // 在途租约未归还，不关闭

        oldLease.close();
        assertEquals(1, oldClient.closes.get()); // 租约归零，retired 客户端关闭
        assertEquals(1, registry.size());

        newLease.close();
        assertEquals(1, registry.size());
    }

    @Test
    void disabledConfigRetiresClientAndCloseRetiredCleansUp() {
        FakeClient client = new FakeClient("v1");
        ModelClientRegistry registry = new ModelClientRegistry(snapshot -> client, Duration.ofSeconds(60));
        ClientLease lease = registry.acquire(1L, cfg("v1"));
        lease.close();

        registry.onConfigChanged(1L, null); // 禁用
        assertEquals(1, client.closes.get()); // 无租约，立即关闭
        assertTrue(registry.keys().isEmpty());
    }
}
