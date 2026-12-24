package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** platform_user 的 JDBC 实现（SQL 仅在本类）。 */
@Repository
public class JdbcPlatformUserRepository implements PlatformUserRepository {

    private static final String COLUMNS =
            "id, username, password_hash, role, status, password_changed_at, created_at, updated_at";
    private static final String DISABLE_SQL = """
            WITH locked_admins AS MATERIALIZED (
                SELECT id
                FROM platform_user
                WHERE role = 'ADMIN' AND status = 'ENABLED'
                ORDER BY id
                FOR UPDATE
            ),
            admin_count AS MATERIALIZED (
                SELECT COUNT(*)::int AS enabled_admins FROM locked_admins
            ),
            target AS MATERIALIZED (
                SELECT p.id, p.role, p.status
                FROM platform_user p
                CROSS JOIN admin_count
                WHERE p.id = ?
                FOR UPDATE OF p
            )
            UPDATE platform_user p
            SET status = 'DISABLED', updated_at = now()
            FROM target t, admin_count c
            WHERE p.id = t.id
              AND t.status = 'ENABLED'
              AND (
                  t.role <> 'ADMIN'
                  OR c.enabled_admins - 1 >= 1
              )
            """;
    private static final String UPDATE_ROLE_STATUS_SQL = """
            WITH locked_admins AS MATERIALIZED (
                SELECT id
                FROM platform_user
                WHERE role = 'ADMIN' AND status = 'ENABLED'
                ORDER BY id
                FOR UPDATE
            ),
            admin_count AS MATERIALIZED (
                SELECT COUNT(*)::int AS enabled_admins FROM locked_admins
            ),
            target AS MATERIALIZED (
                SELECT p.id, p.role, p.status
                FROM platform_user p
                CROSS JOIN admin_count
                WHERE p.id = ?
                FOR UPDATE OF p
            )
            UPDATE platform_user p
            SET role = ?, status = ?, updated_at = now()
            FROM target t, admin_count c
            WHERE p.id = t.id
              AND (
                  NOT (t.role = 'ADMIN' AND t.status = 'ENABLED')
                  OR (? = 'ADMIN' AND ? = 'ENABLED')
                  OR c.enabled_admins - 1 >= 1
              )
            """;

    private final JdbcClient jdbc;

    public JdbcPlatformUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PlatformUser> findByUsername(String username) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM platform_user WHERE username = ?")
                .param(username).query(JdbcPlatformUserRepository::map).optional();
    }

    @Override
    public Optional<PlatformUser> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM platform_user WHERE id = ?")
                .param(id).query(JdbcPlatformUserRepository::map).optional();
    }

    @Override
    public List<PlatformUser> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM platform_user ORDER BY id")
                .query(JdbcPlatformUserRepository::map).list();
    }

    @Override
    public boolean existsByUsername(String username) {
        Boolean result = jdbc.sql("SELECT EXISTS(SELECT 1 FROM platform_user WHERE username = ?)")
                .param(username).query((rs, rowNum) -> rs.getBoolean(1)).single();
        return Boolean.TRUE.equals(result);
    }

    @Override
    public boolean existsAny() {
        Boolean result = jdbc.sql("SELECT EXISTS(SELECT 1 FROM platform_user)")
                .query((rs, rowNum) -> rs.getBoolean(1)).single();
        return Boolean.TRUE.equals(result);
    }

    @Override
    public long insert(String username, String passwordHash, PlatformUserRole role) {
        Long id = jdbc.sql("INSERT INTO platform_user (username, password_hash, role, status) "
                        + "VALUES (?, ?, ?, 'ENABLED') RETURNING id")
                .param(username).param(passwordHash).param(role.name())
                .query((rs, rowNum) -> rs.getLong(1)).single();
        return id == null ? 0L : id;
    }

    @Override
    public void updatePasswordHash(long id, String passwordHash, Instant passwordChangedAt) {
        jdbc.sql("UPDATE platform_user SET password_hash = ?, password_changed_at = ?, updated_at = now() "
                        + "WHERE id = ?")
                .param(passwordHash)
                .param(Timestamp.from(passwordChangedAt))
                .param(id)
                .update();
    }

    @Override
    public void updateStatus(long id, String status) {
        jdbc.sql("UPDATE platform_user SET status = ?, updated_at = now() WHERE id = ?")
                .param(status).param(id).update();
    }

    @Override
    public boolean disableUnlessLastEnabled(long id) {
        int updated = jdbc.sql(DISABLE_SQL).param(id).update();
        return updated > 0;
    }

    @Override
    public boolean updateRoleAndStatusUnlessLastEnabledAdmin(long id, PlatformUserRole role, String status) {
        int updated = jdbc.sql(UPDATE_ROLE_STATUS_SQL)
                .param(id)
                .param(role.name())
                .param(status)
                .param(role.name())
                .param(status)
                .update();
        return updated > 0;
    }

    private static PlatformUser map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp changedAt = rs.getTimestamp("password_changed_at");
        return new PlatformUser(
                rs.getLong("id"),
                rs.getString("username"),
                rs.getString("password_hash"),
                PlatformUserRole.from(rs.getString("role")),
                rs.getString("status"),
                changedAt == null ? null : changedAt.toInstant(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()
        );
    }
}
