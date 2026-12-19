package com.aigw.verify.sse;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.Executors;

@RestController
class SseProbeController {

    static final java.util.concurrent.ExecutorService EXEC = Executors.newVirtualThreadPerTaskExecutor();

    @GetMapping("/api/p0/sse")
    SseEmitter sse() {
        SseEmitter emitter = new SseEmitter(0L);
        EXEC.submit(() -> {
            try {
                emitter.send(SseEmitter.event().name("meta").data("{\"invocationId\":\"inv_1\"}"));
                for (int i = 0; i < 2; i++) {
                    Thread.sleep(80);
                    emitter.send(SseEmitter.event().name("delta").data("d" + i));
                }
                emitter.send(SseEmitter.event().name("done").data("{}"));
                emitter.complete();
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    @GetMapping("/api/p0/sse/slow")
    SseEmitter slow() {
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> {
            SseEarlySendProbeTest.disconnectEvents.add("onCompletion");
            SseEarlySendProbeTest.disconnectLatch.countDown();
        });
        emitter.onError(t -> {
            SseEarlySendProbeTest.disconnectEvents.add("onError:" + t.getClass().getSimpleName());
            SseEarlySendProbeTest.disconnectLatch.countDown();
        });
        emitter.onTimeout(() -> {
            SseEarlySendProbeTest.disconnectEvents.add("onTimeout");
            SseEarlySendProbeTest.disconnectLatch.countDown();
        });
        EXEC.submit(() -> {
            try {
                for (int i = 0; i < 100; i++) {
                    emitter.send(SseEmitter.event().name("tick").data("t" + i));
                    Thread.sleep(200);
                }
                emitter.complete();
            } catch (Exception ignored) {
                // 客户端断开后 send 抛异常，由 onError/onCompletion 记录
            }
        });
        return emitter;
    }
}
