package com.aigw.verify.sse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P0-0 技术验证：Controller 返回 SseEmitter 后由后台虚拟线程 send 的 early-send 顺序与断连回调。
 * 测试应用位于 com.aigw.verify 包，不在主应用扫描范围内。
 */
@SpringBootTest(classes = SseEarlySendProbeTest.TestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration")
class SseEarlySendProbeTest {

    static final List<String> disconnectEvents = new CopyOnWriteArrayList<>();
    static final CountDownLatch disconnectLatch = new CountDownLatch(1);

    @SpringBootApplication
    @Import(SseProbeController.class)
    static class TestApp {
    }

    @LocalServerPort
    int port;

    @Test
    void earlySendOrderAndDisconnectCallback() throws Exception {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        long start = System.nanoTime();
        HttpResponse<InputStream> response = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/p0/sse"))
                        .header("Accept", "text/event-stream").GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertEquals(200, response.statusCode());

        List<String> events = new CopyOnWriteArrayList<>();
        try (InputStream in = response.body()) {
            byte[] buffer = new byte[4096];
            StringBuilder acc = new StringBuilder();
            int n;
            while ((n = in.read(buffer)) != -1) {
                acc.append(new String(buffer, 0, n, StandardCharsets.UTF_8));
                int boundary;
                while ((boundary = acc.indexOf("\n\n")) >= 0) {
                    String frame = acc.substring(0, boundary);
                    acc.delete(0, boundary + 2);
                    for (String line : frame.split("\n")) {
                        if (line.startsWith("event:")) {
                            events.add(line.substring(6).trim());
                            if (events.size() == 1) {
                                long firstMs = (System.nanoTime() - start) / 1_000_000;
                                assertTrue(firstMs < 1000, "first event should arrive early, took " + firstMs + "ms");
                            }
                        }
                    }
                }
                if (events.contains("done")) {
                    break;
                }
            }
        }
        assertEquals(List.of("meta", "delta", "delta", "done"), events);

        HttpResponse<InputStream> slow = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/p0/sse/slow"))
                        .header("Accept", "text/event-stream").GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = slow.body()) {
            byte[] buffer = new byte[512];
            in.read(buffer);
        }
        assertTrue(disconnectLatch.await(5, TimeUnit.SECONDS), "client disconnect should fire callback");
    }
}
