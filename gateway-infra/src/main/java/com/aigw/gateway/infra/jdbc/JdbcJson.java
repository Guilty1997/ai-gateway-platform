package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.json.JsonSupport;

import java.util.List;

/** JSONB ↔ Java 的辅助转换（仅供 infra.jdbc 内的行映射使用）。 */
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
