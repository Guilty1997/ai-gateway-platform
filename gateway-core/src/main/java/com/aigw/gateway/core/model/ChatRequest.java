package com.aigw.gateway.core.model;

/** 业务请求体（POST /api/ai/chat）；字段缺省值由预检与调用方按冻结契约解释。 */
public record ChatRequest(
        String agentId,
        String message,
        String conversationId,
        String requestId,
        Boolean stream,
        Boolean includeToolEvents
) {

    /** 兼容 P0 骨架的简化构造（无 agentId/requestId，仅用于非业务场景）。 */
    public ChatRequest(String conversationId, String message, Boolean stream, Boolean includeToolEvents) {
        this(null, message, conversationId, null, stream, includeToolEvents);
    }

    public boolean streamEnabled() {
        return !Boolean.FALSE.equals(stream);
    }

    public boolean toolEventsEnabled() {
        return Boolean.TRUE.equals(includeToolEvents);
    }
}
