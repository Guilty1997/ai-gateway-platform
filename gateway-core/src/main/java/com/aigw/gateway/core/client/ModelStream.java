package com.aigw.gateway.core.client;

import com.aigw.gateway.core.model.ModelTurnResult;

/**
 * 一次流式模型调用：后台订阅上游并聚合结果；{@code await} 阻塞等待完成。
 * 实现必须在所有终止路径（完成/错误/cancel/中断）释放等待 latch，
 * {@code cancel} 幂等且不阻塞。
 */
public interface ModelStream extends AutoCloseable {

    ModelTurnResult await(long timeoutMs) throws InterruptedException, ModelException;

    /** 完成后可取最终结果；未完成返回 null。 */
    ModelTurnResult result();

    void cancel();

    boolean isCompleted();

    @Override
    default void close() {
        cancel();
    }
}
