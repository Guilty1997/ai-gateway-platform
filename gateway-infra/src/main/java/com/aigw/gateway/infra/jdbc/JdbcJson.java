package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.json.JsonSupport;
import org.postgresql.util.PGobject;

import java.sql.SQLException;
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

    static PGobject jsonb(String json) throws SQLException {
        if (json == null) {
            return null;
        }
        PGobject value = new PGobject();
        value.setType("jsonb");
        value.setValue(json);
        return value;
    }
}
