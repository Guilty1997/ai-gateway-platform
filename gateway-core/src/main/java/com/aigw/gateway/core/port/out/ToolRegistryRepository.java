package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.ToolRegistryEntry;

import java.util.List;
import java.util.Optional;

/** tool_registry 仓储端口。 */
public interface ToolRegistryRepository {

    Optional<ToolRegistryEntry> findByToolName(String toolName);

    List<ToolRegistryEntry> findAll();
}
