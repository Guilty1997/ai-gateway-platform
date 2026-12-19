package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.ModelConfigRecord;

import java.util.List;
import java.util.Optional;

/** model_config 仓储端口（实现位于 gateway-infra.jdbc）。 */
public interface ModelConfigRepository {

    Optional<ModelConfigRecord> findById(long modelId);

    List<ModelConfigRecord> findAll();
}
