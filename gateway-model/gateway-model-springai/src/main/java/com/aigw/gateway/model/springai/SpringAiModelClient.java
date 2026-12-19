package com.aigw.gateway.model.springai;

import com.aigw.gateway.core.client.ClientLease;
import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.client.ModelException;
import com.aigw.gateway.core.client.ModelStream;
import com.aigw.gateway.core.client.ModelStreamListener;
import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.ChatMessage;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.model.ModelRequest;
import com.aigw.gateway.core.model.ModelTurnResult;
import com.aigw.gateway.core.model.ToolCallSpec;
import com.aigw.gateway.core.model.ToolDefinition;
import com.aigw.gateway.core.model.Usage;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIRetryableException;
import com.openai.errors.OpenAIServiceException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;

/**
 * Spring AI 底层 {@link ChatModel} 适配器：
 * 直接调用 {@code call(Prompt)} / {@code stream(Prompt)}，不经过 ChatClient advisor 工具执行链；
 * 工具只下发 JSON Schema（占位 ToolCallback 永不执行）。
 */
final class SpringAiModelClient implements ModelClient {

    private static final int MAX_ATTEMPTS = 2;
    private static final long BACKOFF_MS = 200L;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR_MIN = 500;
    private static final int CAUSE_CHAIN_DEPTH = 10;

    private final ChatModel chatModel;
    private final ModelConfigSnapshot cfg;
    private final Sleeper sleeper;

    SpringAiModelClient(ChatModel chatModel, ModelConfigSnapshot cfg) {
        this(chatModel, cfg, Thread::sleep);
    }

    SpringAiModelClient(ChatModel chatModel, ModelConfigSnapshot cfg, Sleeper sleeper) {
        this.chatModel = chatModel;
        this.cfg = cfg;
        this.sleeper = sleeper;
    }

    /** 重试退避用的休眠抽象，测试中可替换以免真实等待。 */
    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    @Override
    public String configVersion() {
        return cfg.version();
    }

    @Override
    public ModelTurnResult complete(ModelRequest request, ClientLease lease) {
        Prompt prompt = buildPrompt(request);
        ModelException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return fromResponse(chatModel.call(prompt));
            } catch (RuntimeException e) {
                if (!isRetryable(e) || attempt == MAX_ATTEMPTS) {
                    throw toModelException(e);
                }
                last = toModelException(e);
                try {
                    sleeper.sleep(BACKOFF_MS + (long) (Math.random() * 100));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw ModelException.timeout("重试退避被中断", interrupted);
                }
            }
        }
        throw last != null ? last : new ModelException("model call failed", false);
    }

    @Override
    public ModelStream stream(ModelRequest request, ClientLease lease) {
        return stream(request, lease, null);
    }

    /** 流式调用并绑定增量回调（由上层 ModelTurnRunner 实现）。 */
    ModelStream stream(ModelRequest request, ClientLease lease, ModelStreamListener listener) {
        Prompt prompt = buildPrompt(request);
        return new SpringAiModelStream(chatModel.stream(prompt), listener, request.includeUsage());
    }

    private Prompt buildPrompt(ModelRequest request) {
        List<Message> messages = new ArrayList<>();
        for (ChatMessage message : request.messages()) {
            messages.add(toSpringMessage(message));
        }
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(request.modelName() != null ? request.modelName() : cfg.modelName())
                .maxCompletionTokens(request.maxOutputTokens())
                .streamUsage(request.includeUsage())
                .toolCallbacks(buildToolCallbacks(request.tools()))
                .build();
        return new Prompt(messages, options);
    }

    private static Message toSpringMessage(ChatMessage message) {
        return switch (message.role()) {
            case ChatMessage.ROLE_SYSTEM -> new SystemMessage(message.content());
            case ChatMessage.ROLE_USER -> new UserMessage(message.content());
            case ChatMessage.ROLE_TOOL -> ToolResponseMessage.builder()
                    .responses(List.of(new ToolResponseMessage.ToolResponse(
                            message.toolCallId(), toolNameOf(message), message.content())))
                    .build();
            case ChatMessage.ROLE_ASSISTANT -> assistantWithToolCalls(message);
            default -> new UserMessage(message.content());
        };
    }

    private static String toolNameOf(ChatMessage message) {
        return message.toolCallId() == null ? "tool" : message.toolCallId();
    }

    private static AssistantMessage assistantWithToolCalls(ChatMessage message) {
        if (message.toolCalls().isEmpty()) {
            return new AssistantMessage(message.content() == null ? "" : message.content());
        }
        List<AssistantMessage.ToolCall> calls = new ArrayList<>();
        for (ToolCallSpec call : message.toolCalls()) {
            calls.add(new AssistantMessage.ToolCall(call.id(), "function", call.name(), call.arguments()));
        }
        return AssistantMessage.builder()
                .content(message.content() == null ? "" : message.content())
                .toolCalls(calls)
                .build();
    }

    /**
     * 工具定义只以 JSON Schema 下发：占位 ToolCallback 的 call 永不执行（断言式抛错），
     * 满足「不经过 advisor 执行 Java 方法」的约束。
     */
    private static List<ToolCallback> buildToolCallbacks(List<ToolDefinition> tools) {
        List<ToolCallback> callbacks = new ArrayList<>();
        for (ToolDefinition tool : tools) {
            callbacks.add(new SchemaOnlyToolCallback(tool));
        }
        return callbacks;
    }

    static ModelTurnResult fromResponse(ChatResponse response) {
        if (response == null || response.getResult() == null) {
            return new ModelTurnResult("", List.of(), "stop", null);
        }
        AssistantMessage output = response.getResult().getOutput();
        String content = output.getText();
        List<ToolCallSpec> toolCalls = new ArrayList<>();
        for (AssistantMessage.ToolCall call : output.getToolCalls()) {
            toolCalls.add(new ToolCallSpec(call.id(), call.name(), call.arguments()));
        }
        String finishReason = response.getResult().getMetadata() != null
                ? response.getResult().getMetadata().getFinishReason() : null;
        Usage usage = extractUsage(response);
        return new ModelTurnResult(content == null ? "" : content, toolCalls, finishReason, usage);
    }

    static Usage extractUsage(ChatResponse response) {
        if (response.getMetadata() == null || response.getMetadata().getUsage() == null) {
            return null;
        }
        org.springframework.ai.chat.metadata.Usage u = response.getMetadata().getUsage();
        Integer prompt = u.getPromptTokens();
        Integer completion = u.getCompletionTokens();
        if (prompt == null && completion == null) {
            return null;
        }
        return Usage.of(prompt == null ? 0 : prompt, completion == null ? 0 : completion);
    }

    /** 基于 SDK 异常类型与 HTTP 状态码判定可重试性，不依赖异常文案。 */
    private static boolean isRetryable(Throwable error) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < CAUSE_CHAIN_DEPTH;
             depth++, current = current.getCause()) {
            if (current instanceof ModelException modelException) {
                return modelException.isRetryable();
            }
            if (current instanceof OpenAIServiceException serviceException) {
                int status = serviceException.statusCode();
                return status == TOO_MANY_REQUESTS || status >= SERVER_ERROR_MIN;
            }
            if (current instanceof OpenAIRetryableException || current instanceof OpenAIIoException) {
                return true;
            }
            if (current instanceof SocketTimeoutException
                    || current instanceof ConnectException
                    || current instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private static ModelException toModelException(Throwable e) {
        if (e instanceof ModelException modelException) {
            return modelException;
        }
        return ModelException.upstream("模型调用失败: " + e.getMessage(), e, isRetryable(e));
    }
}
