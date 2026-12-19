package com.aigw.gateway.core.model;

/** 业务请求体（POST /api/ai/chat）。 */
public record ChatRequest(String conversationId, String message, Boolean stream, Boolean includeToolEvents) {
}
