package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.AgentConfig;
import com.aigw.gateway.core.port.out.AgentRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** agent 的 JDBC 实现（SQL 只在 infra.jdbc）。 */
@Repository
public class JdbcAgentRepository implements AgentRepository {

    private static final String COLUMNS =
            "id, name, system_prompt, model_id, tool_ids, memory_enabled, status, "
                    + "max_tool_rounds, max_history_messages, max_history_tokens";

    private final JdbcClient jdbc;

    public JdbcAgentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AgentConfig> findById(long agentId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM agent WHERE id = ? AND deleted_at IS NULL")
                .param(agentId).query(JdbcAgentRepository::map).optional();
    }

    @Override
    public boolean isAuthorized(String appId, long agentId) {
        Boolean authorized = jdbc.sql("SELECT EXISTS(SELECT 1 FROM app_agent WHERE app_id = ? AND agent_id = ?)")
                .param(appId).param(agentId).query((rs, rowNum) -> rs.getBoolean(1)).single();
        return Boolean.TRUE.equals(authorized);
    }

    private static AgentConfig map(ResultSet rs, int rowNum) throws SQLException {
        return new AgentConfig(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("system_prompt"),
                rs.getLong("model_id"),
                JdbcJson.longList(rs.getString("tool_ids")),
                rs.getBoolean("memory_enabled"),
                rs.getString("status"),
                rs.getInt("max_tool_rounds"),
                rs.getInt("max_history_messages"),
                rs.getInt("max_history_tokens")
        );
    }
}
