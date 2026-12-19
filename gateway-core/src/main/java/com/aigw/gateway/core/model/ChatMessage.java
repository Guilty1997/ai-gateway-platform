package com.aigw.gateway.core.model;

import java.util.List;

/**
 * 与 OpenAI Chat Completions 协议对齐的统一消息模型。
 * role 取值：system / user / assistant / tool。
 */
public record ChatMessage(String role, String content, List<ToolCallSpec> toolCalls, String toolCallId) {

    public static final String ROLE_SYSTEM = "system";
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_TOOL = "tool";

    public ChatMessage {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public static ChatMessage system(String content) {
        return new ChatMessage(ROLE_SYSTEM, content, List.of(), null);
    }

    public static ChatMessage user(String content) {
        return new ChatMessage(ROLE_USER, content, List.of(), null);
    }

    public static ChatMessage assistant(String content) {
        return new ChatMessage(ROLE_ASSISTANT, content, List.of(), null);
    }

    public static ChatMessage assistant(String content, List<ToolCallSpec> toolCalls) {
        return new ChatMessage(ROLE_ASSISTANT, content, toolCalls, null);
    }

    public static ChatMessage tool(String toolCallId, String content) {
        return new ChatMessage(ROLE_TOOL, content, List.of(), toolCallId);
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
