package com.aigw.gateway.core.spi;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 并发许可句柄：单一所有者、幂等释放（CAS 保证 releaseAction 只执行一次）。
 *
 * <p>所有权通过 request attribute 声明式转移：Filter 创建后放入 attribute，Controller 用
 * removeAttribute 原子认领（只有一个认领者），未认领的由 Filter 在 finally 兜底释放。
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
