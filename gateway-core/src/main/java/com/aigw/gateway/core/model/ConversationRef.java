package com.aigw.gateway.core.model;

/** 会话引用（对外只暴露 conversationId，pk 仅库内使用）。 */
public record ConversationRef(long pk, String appId, String openId, long agentId, String conversationId) {
}
