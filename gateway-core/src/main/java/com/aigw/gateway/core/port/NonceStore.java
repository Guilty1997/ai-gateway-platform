package com.aigw.gateway.core.port;

/** nonce 原子消耗端口（Caffeine + 信号量，fail-closed；实现位于 gateway-infra.cache）。 */
public interface NonceStore {

    enum ConsumeResult {
        ACCEPTED,
        REPLAYED,
        CAPACITY_EXCEEDED
    }

    ConsumeResult tryConsume(String appId, String nonce);
}
