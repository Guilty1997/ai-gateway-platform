package com.aigw.gateway.core.port;

import java.util.function.Supplier;

/** 短事务边界（实现位于 gateway-infra，基于 TransactionTemplate）。 */
public interface TxRunner {

    <T> T inTx(Supplier<T> action);

    default void inTx(Runnable action) {
        inTx(() -> {
            action.run();
            return null;
        });
    }
}
