package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.port.out.ModelConfigRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** model_config 的 JDBC 实现（SQL 只在 infra.jdbc）。 */
@Repository
public class JdbcModelConfigRepository implements ModelConfigRepository {

    private static final String COLUMNS =
            "id, provider, base_url, api_key_enc, model_name, enabled, timeout_ms, "
                    + "connect_timeout_ms, context_window, max_output_tokens, deleted_at";

    private final JdbcClient jdbc;

    public JdbcModelConfigRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ModelConfigRecord> findById(long modelId) {
        return jdbc.sql("SELECT " + COLUMNS
                        + " FROM model_config WHERE id = ? AND deleted_at IS NULL")
                .param(modelId).query(JdbcModelConfigRepository::map).optional();
    }

    @Override
    public List<ModelConfigRecord> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM model_config WHERE deleted_at IS NULL")
                .query(JdbcModelConfigRepository::map).list();
    }

    private static ModelConfigRecord map(ResultSet rs, int rowNum) throws SQLException {
        return new ModelConfigRecord(
                rs.getLong("id"),
                rs.getString("provider"),
                rs.getString("base_url"),
                rs.getString("api_key_enc"),
                rs.getString("model_name"),
                rs.getBoolean("enabled"),
                rs.getLong("timeout_ms"),
                rs.getLong("connect_timeout_ms"),
                rs.getInt("context_window"),
                rs.getInt("max_output_tokens"),
                rs.getTimestamp("deleted_at") != null
        );
    }
}
