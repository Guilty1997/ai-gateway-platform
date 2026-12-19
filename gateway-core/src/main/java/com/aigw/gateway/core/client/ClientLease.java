package com.aigw.gateway.core.client;

/**
 * 模型客户端租约（core 侧抽象）。
 * 具体实现（lease 计数、retired 标记、compute 串行化）位于 gateway-model.registry。
 */
public interface ClientLease extends AutoCloseable {

    /** 客户端缓存键：{@code modelId:configVersion}。 */
    String clientKey();

    @Override
    void close();
}
