package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.ConversationRef;

import java.util.Optional;

/** conversation 仓储端口。 */
public interface ConversationRepository {

    Optional<ConversationRef> findById(long pk);

    Optional<ConversationRef> findByAppIdAndConversationId(String appId, String conversationId);

    long insert(String appId, String openId, long agentId, String conversationId);
}
