package com.aigw.gateway.core.client;

/** 流式模型文本增量回调。 */
@FunctionalInterface
public interface ModelStreamListener {

    void onDelta(String text);
}
