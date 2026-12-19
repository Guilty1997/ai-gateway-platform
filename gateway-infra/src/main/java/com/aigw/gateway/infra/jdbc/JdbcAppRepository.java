package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.port.out.AppRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** app 的 JDBC 实现（SQL 只在 infra.jdbc，见详细设计 §3.2）。 */
@Repository
public class JdbcAppRepository implements AppRepository {

    private static final String COLUMNS =
            "app_id, secret_enc, name, status, ip_whitelist, redirect_uris, deleted_at";

    private final JdbcClient jdbc;

    public JdbcAppRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AppRecord> findByAppId(String appId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM app WHERE app_id = ? AND deleted_at IS NULL")
                .param(appId).query(JdbcAppRepository::map).optional();
    }

    private static AppRecord map(ResultSet rs, int rowNum) throws SQLException {
        return new AppRecord(
                rs.getString("app_id"),
                rs.getString("secret_enc"),
                rs.getString("name"),
                rs.getString("status"),
                JdbcJson.stringList(rs.getString("ip_whitelist")),
                JdbcJson.stringList(rs.getString("redirect_uris")),
                rs.getTimestamp("deleted_at") != null
        );
    }
}
