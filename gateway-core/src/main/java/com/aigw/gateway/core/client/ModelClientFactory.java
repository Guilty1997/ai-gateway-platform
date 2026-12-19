package com.aigw.gateway.core.client;

import com.aigw.gateway.core.model.ModelConfigSnapshot;

/** 按配置快照创建底层模型客户端（实现位于 gateway-model-springai，由 gateway-boot 装配）。 */
public interface ModelClientFactory {

    ModelClient create(ModelConfigSnapshot snapshot);
}
