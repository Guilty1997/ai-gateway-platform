package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.AgentConfig;

import java.util.Optional;

/** agent 仓储端口（实现位于 gateway-infra.jdbc）。 */
public interface AgentRepository {

    Optional<AgentConfig> findById(long agentId);

    boolean isAuthorized(String appId, long agentId);
}
