package com.aigw.gateway.core.spi;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 并发许可句柄：单一所有者、幂等释放（CAS 只执行一次 releaseAction）。
 * 声明式所有权转移见详细设计 §5.4（Filter → request attribute → Controller removeAttribute 认领）。
 */
public final class PermitHandle implements AutoCloseable {

    private final AtomicBoolean released = new AtomicBoolean(false);
    private final Runnable releaseAction;

    public PermitHandle(Runnable releaseAction) {
        this.releaseAction = releaseAction;
    }

    @Override
    public void close() {
        if (released.compareAndSet(false, true)) {
            releaseAction.run();
        }
    }

    public boolean isReleased() {
        return released.get();
    }
}
