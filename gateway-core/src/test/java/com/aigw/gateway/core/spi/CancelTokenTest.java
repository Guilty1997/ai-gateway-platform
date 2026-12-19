package com.aigw.gateway.core.spi;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class CancelTokenTest {

    @Test
    void firstReasonWinsAndRegisteredActionsRun() {
        CancelToken token = new CancelToken();
        AtomicInteger runs = new AtomicInteger();
        AutoCloseable registration = token.register(runs::incrementAndGet);

        assertThat(token.cancel(CancelReason.TIMEOUT)).isTrue();
        assertThat(token.cancel(CancelReason.CLIENT_CLOSED)).isFalse();
        assertThat(token.reason()).isEqualTo(CancelReason.TIMEOUT);
        assertThat(token.isCancelled()).isTrue();
        assertThat(runs.get()).isEqualTo(1);
        assertThat(registration).isNotNull();
    }

    @Test
    void registerAfterCancelRunsImmediately() {
        CancelToken token = new CancelToken();
        token.cancel(CancelReason.CLIENT_CLOSED);
        AtomicBoolean ran = new AtomicBoolean();
        token.register(() -> ran.set(true));
        assertThat(ran).isTrue();
    }

    @Test
    void unregisterPreventsAction() throws Exception {
        CancelToken token = new CancelToken();
        AtomicBoolean ran = new AtomicBoolean();
        AutoCloseable registration = token.register(() -> ran.set(true));
        registration.close();
        token.cancel(CancelReason.TIMEOUT);
        assertThat(ran).isFalse();
    }

    @Test
    void sealMakesCancelNoOp() {
        CancelToken token = new CancelToken();
        AtomicBoolean ran = new AtomicBoolean();
        token.register(() -> ran.set(true));
        token.seal();
        assertThat(token.cancel(CancelReason.TIMEOUT)).isFalse();
        assertThat(ran).isFalse();
        assertThat(token.isCancelled()).isFalse();
    }

    @Test
    void interruptsExecutionThreadButNotCallerThread() throws Exception {
        CancelToken token = new CancelToken();
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        List<String> events = new CopyOnWriteArrayList<>();
        Thread worker = new Thread(() -> {
            token.bindExecutionThread(Thread.currentThread());
            token.register(() -> events.add("action"));
            waiting.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                events.add("interrupted");
                interrupted.countDown();
            }
        }, "execution-worker");
        worker.start();
        assertThat(waiting.await(2, TimeUnit.SECONDS)).isTrue();

        token.cancel(CancelReason.CLIENT_CLOSED);
        assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(Thread.currentThread().isInterrupted()).isFalse();
        assertThat(events).containsExactly("action", "interrupted");
        assertThat(token.cancel(CancelReason.TIMEOUT)).isFalse();
        worker.join(2000);
    }

    @Test
    void clearExecutionThreadStopsFutureInterrupts() {
        CancelToken token = new CancelToken();
        token.bindExecutionThread(Thread.currentThread());
        token.clearExecutionThread();
        token.cancel(CancelReason.TIMEOUT);
        assertThat(Thread.currentThread().isInterrupted()).isFalse();
    }

    @Test
    void permitHandleReleasesExactlyOnce() {
        AtomicInteger released = new AtomicInteger();
        PermitHandle handle = new PermitHandle(released::incrementAndGet);
        handle.close();
        handle.close();
        assertThat(released.get()).isEqualTo(1);
        assertThat(handle.isReleased()).isTrue();
    }
}
