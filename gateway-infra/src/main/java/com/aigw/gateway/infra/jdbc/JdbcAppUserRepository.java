package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** app_user 的 JDBC 实现，所有查询都以 app_id 为首要隔离条件。 */
@Repository
public class JdbcAppUserRepository implements AppUserRepository {

    private static final String COLUMNS =
            "id, app_id, open_id, display_name, status, platform_user_id, created_at, updated_at";
    private static final String FILTER =
            " WHERE app_id = ?"
                    + " AND (CAST(? AS VARCHAR) IS NULL OR status = ?)"
                    + " AND (CAST(? AS VARCHAR) IS NULL"
                    + " OR open_id ILIKE ? ESCAPE '\\'"
                    + " OR COALESCE(display_name, '') ILIKE ? ESCAPE '\\')";
    private static final String UPSERT = """
            INSERT INTO app_user (app_id, open_id, display_name, status, platform_user_id, created_at, updated_at)
            VALUES (?, ?, ?, ?, NULL, now(), now())
            ON CONFLICT (app_id, open_id) DO UPDATE
            SET display_name = EXCLUDED.display_name,
                status = EXCLUDED.status,
                updated_at = now()
            RETURNING id, app_id, open_id, display_name, status, platform_user_id, created_at, updated_at
            """;

    private final JdbcClient jdbc;

    public JdbcAppUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AppUser> findByAppIdAndOpenId(String appId, String openId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM app_user WHERE app_id = ? AND open_id = ?")
                .param(appId).param(openId).query(JdbcAppUserRepository::map).optional();
    }

    @Override
    public long countByApp(String appId, String status, String keyword) {
        String pattern = pattern(keyword);
        Long count = jdbc.sql("SELECT COUNT(*) FROM app_user" + FILTER)
                .param(appId).param(status).param(status)
                .param(pattern).param(pattern).param(pattern)
                .query((rs, rowNum) -> rs.getLong(1)).single();
        return count == null ? 0L : count;
    }

    @Override
    public List<AppUser> findByApp(String appId, String status, String keyword, int offset, int limit) {
        String pattern = pattern(keyword);
        return jdbc.sql("SELECT " + COLUMNS + " FROM app_user" + FILTER
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?")
                .param(appId).param(status).param(status)
                .param(pattern).param(pattern).param(pattern)
                .param(limit).param(offset)
                .query(JdbcAppUserRepository::map).list();
    }

    @Override
    public AppUser upsert(String appId, AppUserUpsert input) {
        return jdbc.sql(UPSERT)
                .param(appId)
                .param(input.openId())
                .param(input.displayName())
                .param(input.status())
                .query(JdbcAppUserRepository::map)
                .single();
    }

    @Override
    public void upsertAll(String appId, List<AppUserUpsert> inputs) {
        for (AppUserUpsert input : inputs) {
            upsert(appId, input);
        }
    }

    private static String pattern(String keyword) {
        if (keyword == null) {
            return null;
        }
        String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static AppUser map(ResultSet rs, int rowNum) throws SQLException {
        long platformUserId = rs.getLong("platform_user_id");
        Long nullablePlatformUserId = rs.wasNull() ? null : platformUserId;
        return new AppUser(
                rs.getLong("id"),
                rs.getString("app_id"),
                rs.getString("open_id"),
                rs.getString("display_name"),
                rs.getString("status"),
                nullablePlatformUserId,
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()
        );
    }
}
