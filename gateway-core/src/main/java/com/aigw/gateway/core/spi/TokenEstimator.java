package com.aigw.gateway.core.spi;

import com.aigw.gateway.core.model.ToolDefinition;

import java.util.List;

/** Token 估算端口（版本冻结，如 approx-v1）。 */
public interface TokenEstimator {

    String version();

    int estimate(String text);

    int estimateMessages(List<String> texts);

    int estimateTools(List<ToolDefinition> tools);
}
