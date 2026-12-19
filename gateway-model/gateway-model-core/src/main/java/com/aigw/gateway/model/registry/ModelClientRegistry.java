package com.aigw.gateway.model.registry;

import com.aigw.gateway.core.client.ClientLease;
import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.client.ModelClientFactory;
import com.aigw.gateway.core.model.ModelConfigSnapshot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 模型客户端注册表与租约（详细设计 §7.2）：按 {@code modelId:configVersion} 缓存客户端，
 * 配置变更只标记 retired、不打断在途请求；租约归零后关闭旧客户端。
 *
 * <p>acquire / release / onConfigChanged / closeRetired 对同一 key 的读写全部在
 * {@code clients.compute} 内串行化，避免「release 关旧客户端」与
 * 「acquire 取到已关闭客户端」竞态。
 */
public final class ModelClientRegistry {

    private static final String DISABLED = "DISABLED";

    private static final class ManagedClient {
        final ModelClient client;
        int leases;
        boolean retired;
        Instant retiredAt;

        ManagedClient(ModelClient client) {
            this.client = client;
        }
    }

    private final ConcurrentMap<String, ManagedClient> clients = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, String> activeVersion = new ConcurrentHashMap<>();
    private final ModelClientFactory factory;
    private final Clock clock;
    private final Duration forceCloseAfter;

    public ModelClientRegistry(ModelClientFactory factory, Clock clock, Duration forceCloseAfter) {
        this.factory = factory;
        this.clock = clock;
        this.forceCloseAfter = forceCloseAfter;
    }

    public ModelClientRegistry(ModelClientFactory factory, Duration forceCloseAfter) {
        this(factory, Clock.systemUTC(), forceCloseAfter);
    }

    /** 准备段调用：按快照版本获取客户端租约。 */
    public ClientLease acquire(long modelId, ModelConfigSnapshot cfg) {
        String key = modelId + ":" + cfg.version();
        activeVersion.computeIfAbsent(modelId, id -> key);
        ManagedClient managed = clients.compute(key, (k, existing) -> {
            ManagedClient target = existing;
            if (target == null) {
                target = new ManagedClient(factory.create(cfg));
            }
            if (!key.equals(activeVersion.get(modelId))) {
                target.retired = true;
                if (target.retiredAt == null) {
                    target.retiredAt = clock.instant();
                }
            }
            target.leases++;
            return target;
        });
        return new RegistryLease(key, managed.client);
    }

    /** 管理端配置变更：新版本 key 或 null（禁用/删除 → 哨兵），旧客户端标 retired。 */
    public void onConfigChanged(long modelId, String newVersionKeyOrNull) {
        activeVersion.put(modelId, newVersionKeyOrNull == null ? DISABLED : newVersionKeyOrNull);
        Instant now = clock.instant();
        for (String key : List.copyOf(clients.keySet())) {
            if (!key.startsWith(modelId + ":")) {
                continue;
            }
            clients.computeIfPresent(key, (k, managed) -> {
                if (!managed.retired) {
                    managed.retired = true;
                    managed.retiredAt = now;
                }
                if (managed.leases == 0) {
                    managed.client.close();
                    return null;
                }
                return managed;
            });
        }
    }

    /** 定时清理：retired 且租约归零立即关闭；超过强关阈值强制关闭。 */
    public int closeRetired() {
        int closed = 0;
        Instant now = clock.instant();
        for (String key : List.copyOf(clients.keySet())) {
            var result = clients.compute(key, (k, managed) -> {
                if (managed == null || !managed.retired) {
                    return managed;
                }
                boolean idle = managed.leases == 0;
                boolean expired = managed.retiredAt != null
                        && now.isAfter(managed.retiredAt.plus(forceCloseAfter));
                if (idle || expired) {
                    managed.client.close();
                    return null;
                }
                return managed;
            });
            if (result == null) {
                closed++;
            }
        }
        return closed;
    }

    /** 当前缓存客户端数（含 retired），用于监控与测试。 */
    public int size() {
        return clients.size();
    }

    private final class RegistryLease implements ClientLease {
        private final String key;
        private final ModelClient client;
        private boolean closed;

        RegistryLease(String key, ModelClient client) {
            this.key = key;
            this.client = client;
        }

        @Override
        public String clientKey() {
            return key;
        }

        /**
         * 返回租约绑定的客户端（供执行段使用；包外通过 registry 提供的 accessor 获取）。
         */
        ModelClient client() {
            return client;
        }

        @Override
        public void close() {
            synchronized (this) {
                if (closed) {
                    return;
                }
                closed = true;
            }
            clients.computeIfPresent(key, (k, managed) -> {
                managed.leases--;
                if (managed.retired && managed.leases == 0) {
                    managed.client.close();
                    return null;
                }
                return managed;
            });
        }
    }

    /**
     * 从租约取出客户端。执行段持有的是 core 侧 {@link ClientLease} 接口，
     * 这里提供静态桥接以便 boot 装配时把租约还原为具体客户端。
     */
    public ModelClient clientOf(ClientLease lease) {
        if (lease instanceof RegistryLease registryLease) {
            return registryLease.client();
        }
        throw new IllegalArgumentException("lease not managed by this registry");
    }

    /** 测试/监控用：当前所有客户端 key 快照。 */
    public List<String> keys() {
        return new ArrayList<>(clients.keySet());
    }
}
