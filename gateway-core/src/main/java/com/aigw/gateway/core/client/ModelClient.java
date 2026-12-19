package com.aigw.gateway.core.client;

import com.aigw.gateway.core.model.ModelRequest;
import com.aigw.gateway.core.model.ModelTurnResult;

/**
 * 模型客户端抽象：一次调用对应一轮模型输出；工具循环由平台上层（gateway-chat）驱动。
 */
public interface ModelClient extends AutoCloseable {

    ModelStream stream(ModelRequest request, ClientLease lease);

    ModelTurnResult complete(ModelRequest request, ClientLease lease);

    String configVersion();

    @Override
    default void close() {
    }
}
