package com.aigw.gateway.core.spi;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 请求级取消令牌：
 * <ul>
 *   <li>首次 {@link #cancel(CancelReason)} 生效，后续原因不覆盖；</li>
 *   <li>已注册的取消动作（模型 stream.cancel / 工具 FutureTask.cancel）立即执行；</li>
 *   <li>只 interrupt 绑定的执行段线程，不中断容器回调/writer 线程；</li>
 *   <li>{@link #seal()} 后 cancel 为 no-op，避免正常终态后的回调中断清理阶段。</li>
 * </ul>
 */
public final class CancelToken {

    private final Object lock = new Object();
    private final Set<Runnable> actions = new LinkedHashSet<>();
    private CancelReason reason;
    private boolean sealed;
    private Thread executionThread;

    /**
     * 首次取消生效并立即执行已注册的取消动作；重复取消或封口后调用为 no-op。
     *
     * @param cancelReason 取消原因，null 视为 {@link CancelReason#CLIENT_CLOSED}
     * @return true 表示本次调用首次设置取消原因
     */
    public boolean cancel(CancelReason cancelReason) {
        List<Runnable> toRun;
        Thread thread;
        synchronized (lock) {
            if (sealed || reason != null) {
                return false;
            }
            reason = cancelReason == null ? CancelReason.CLIENT_CLOSED : cancelReason;
            toRun = new ArrayList<>(actions);
            actions.clear();
            thread = executionThread;
        }
        for (Runnable action : toRun) {
            runQuietly(action);
        }
        if (thread != null && thread != Thread.currentThread() && thread.isAlive()) {
            thread.interrupt();
        }
        return true;
    }

    public boolean isCancelled() {
        return reason != null;
    }

    public CancelReason reason() {
        return reason;
    }

    public boolean isSealed() {
        return sealed;
    }

    /**
     * 注册当前正在等待的操作的取消动作；若已取消则立即执行；若已封口则忽略。
     *
     * @param cancelAction 取消时执行的动作，失败不影响其余动作与线程中断
     * @return 句柄，等待结束后关闭以注销该动作
     */
    public AutoCloseable register(Runnable cancelAction) {
        boolean runNow;
        synchronized (lock) {
            if (sealed) {
                return () -> { };
            }
            runNow = reason != null;
            if (!runNow) {
                actions.add(cancelAction);
                return () -> {
                    synchronized (lock) {
                        actions.remove(cancelAction);
                    }
                };
            }
        }
        if (runNow) {
            runQuietly(cancelAction);
        }
        return () -> { };
    }

    /** 绑定执行段线程（仅该线程会被 interrupt）。 */
    public void bindExecutionThread(Thread thread) {
        synchronized (lock) {
            if (!sealed && reason == null) {
                executionThread = thread;
            }
        }
    }

    public void clearExecutionThread() {
        synchronized (lock) {
            if (executionThread == Thread.currentThread()) {
                executionThread = null;
            }
        }
    }

    /** 终态确定/执行段退出后封口：此后 cancel 不再执行动作也不再 interrupt。 */
    public void seal() {
        synchronized (lock) {
            sealed = true;
            actions.clear();
            executionThread = null;
        }
    }

    private static void runQuietly(Runnable action) {
        if (action == null) {
            return;
        }
        try {
            action.run();
        } catch (RuntimeException ignored) {
            // 取消动作失败不得阻止其余动作与中断
        }
    }
}
