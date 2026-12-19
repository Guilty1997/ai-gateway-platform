package com.aigw.gateway.model.springai;

import com.aigw.gateway.core.client.ModelException;
import com.aigw.gateway.core.client.ModelStream;
import com.aigw.gateway.core.client.ModelStreamListener;
import com.aigw.gateway.core.model.ModelTurnResult;
import com.aigw.gateway.core.model.ToolCallSpec;
import com.aigw.gateway.core.model.Usage;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 后台订阅 {@code Flux<ChatResponse>} 的流式模型调用。
 *
 * <p>latch 在所有终止路径最多释放一次：正常完成 / onError / 取消 / 订阅失败 /
 * 超时主动 cancel，保证 {@code cancel()} 与 {@code await()} 的等待线程都能立即唤醒。
 */
final class SpringAiModelStream implements ModelStream {

    private final CountDownLatch latch = new CountDownLatch(1);
    private final AtomicBoolean done = new AtomicBoolean();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicReference<Throwable> error = new AtomicReference<>();
    private final AtomicReference<ModelTurnResult> result = new AtomicReference<>();
    private final AtomicReference<Disposable> subscription = new AtomicReference<>();
    private final ModelStreamListener listener;
    private final boolean includeUsage;

    private final StringBuilder content = new StringBuilder();
    private final Map<String, ToolCallAccumulator> toolCalls = new LinkedHashMap<>();
    private ToolCallAccumulator lastToolCall;
    private volatile Usage usage;
    private volatile String finishReason;

    SpringAiModelStream(Flux<ChatResponse> flux, ModelStreamListener listener, boolean includeUsage) {
        this.listener = listener;
        this.includeUsage = includeUsage;
        try {
            Disposable disposable = flux
                    .doOnNext(this::accumulate)
                    .doOnError(this::onError)
                    .doOnComplete(this::complete)
                    .subscribe();
            subscription.set(disposable);
            if (cancelled.get()) {
                disposable.dispose();
            }
        } catch (RuntimeException e) {
            onError(e);
        }
    }

    @Override
    public ModelTurnResult await(long timeoutMs) throws InterruptedException, ModelException {
        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            cancel();
            throw ModelException.timeout("流式模型调用超时", null);
        }
        Throwable failure = error.get();
        if (failure != null) {
            if (failure instanceof ModelException modelException) {
                throw modelException;
            }
            throw new ModelException("流式模型调用失败", failure, false);
        }
        return result.get();
    }

    @Override
    public ModelTurnResult result() {
        return result.get();
    }

    @Override
    public void cancel() {
        cancelled.set(true);
        Disposable disposable = subscription.get();
        if (disposable != null) {
            disposable.dispose();
        }
        // 取消后仍暴露已聚合内容，供日志/指标查询
        finishOnce();
    }

    @Override
    public boolean isCompleted() {
        return done.get();
    }

    private void accumulate(ChatResponse response) {
        if (response == null) {
            return;
        }
        // usage 末帧的 choices 为空（getResult() 可能为 null），必须先于 result 检查提取
        Usage parsed = SpringAiModelClient.extractUsage(response);
        if (parsed != null) {
            usage = parsed;
        }
        if (response.getResult() != null && response.getResult().getMetadata() != null
                && response.getResult().getMetadata().getFinishReason() != null) {
            finishReason = response.getResult().getMetadata().getFinishReason();
        }
        if (response.getResult() == null) {
            return;
        }
        AssistantMessage output = response.getResult().getOutput();
        if (output == null) {
            return;
        }
        String text = output.getText();
        if (text != null && !text.isEmpty()) {
            content.append(text);
            if (listener != null) {
                listener.onDelta(text);
            }
        }
        for (AssistantMessage.ToolCall call : output.getToolCalls()) {
            ToolCallAccumulator acc = accumulatorFor(call);
            if (call.id() != null && !call.id().isEmpty()) {
                acc.id = call.id();
            }
            if (call.name() != null && !call.name().isEmpty()) {
                acc.name = call.name();
            }
            if (call.arguments() != null && !call.arguments().isEmpty()) {
                acc.arguments.append(call.arguments());
            }
        }
    }

    /**
     * OpenAI 增量碎片中 id 只在首帧出现、后续帧为 null；
     * 以 call id 字符串为 key（LinkedHashMap 保序），
     * null-id 帧归并到最近一次写入的 accumulator，
     * 新 id 新建条目，避免 hashCode 碰撞。
     */
    private ToolCallAccumulator accumulatorFor(AssistantMessage.ToolCall call) {
        String callId = call.id();
        if (callId != null && !callId.isEmpty()) {
            ToolCallAccumulator existing = toolCalls.computeIfAbsent(callId, key -> {
                ToolCallAccumulator created = new ToolCallAccumulator();
                created.id = key;
                return created;
            });
            lastToolCall = existing;
            return existing;
        }
        if (lastToolCall != null) {
            return lastToolCall;
        }
        ToolCallAccumulator created = new ToolCallAccumulator();
        toolCalls.put("#" + toolCalls.size(), created);
        lastToolCall = created;
        return created;
    }

    private void onError(Throwable throwable) {
        error.compareAndSet(null, throwable);
        finishOnce();
    }

    private void complete() {
        finishOnce();
    }

    private void finishOnce() {
        if (!done.compareAndSet(false, true)) {
            return;
        }
        List<ToolCallSpec> calls = new ArrayList<>();
        for (ToolCallAccumulator acc : toolCalls.values()) {
            calls.add(new ToolCallSpec(acc.id, acc.name, acc.arguments.toString()));
        }
        result.set(new ModelTurnResult(content.toString(), calls,
                finishReason == null ? "stop" : finishReason, includeUsage ? usage : null));
        latch.countDown();
    }

    private static final class ToolCallAccumulator {
        String id;
        String name;
        final StringBuilder arguments = new StringBuilder();
    }
}
