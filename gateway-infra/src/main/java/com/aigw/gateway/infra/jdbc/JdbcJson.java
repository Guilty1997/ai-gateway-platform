package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.json.JsonSupport;

import java.util.List;

/** JSONB ↔ Java 的辅助转换（SQL 层内的 JSON 列映射，见详细设计 §3.2）。 */
final class JdbcJson {

    private JdbcJson() {
    }

    static List<String> stringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return JsonSupport.readTree(json).values().stream()
                .map(node -> node.asString())
                .toList();
    }

    static List<Long> longList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return JsonSupport.readTree(json).values().stream()
                .map(node -> node.asLong())
                .toList();
    }
}
