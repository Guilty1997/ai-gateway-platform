package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** platform_user 的 JDBC 实现（SQL 仅在本类）。 */
@Repository
public class JdbcPlatformUserRepository implements PlatformUserRepository {

    private static final String COLUMNS =
            "id, username, password_hash, status, created_at, updated_at";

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
    public long insert(String username, String passwordHash) {
        Long id = jdbc.sql("INSERT INTO platform_user (username, password_hash, status) "
                        + "VALUES (?, ?, 'ENABLED') RETURNING id")
                .param(username).param(passwordHash)
                .query((rs, rowNum) -> rs.getLong(1)).single();
        return id == null ? 0L : id;
    }

    @Override
    public void updatePasswordHash(long id, String passwordHash) {
        jdbc.sql("UPDATE platform_user SET password_hash = ?, updated_at = now() WHERE id = ?")
                .param(passwordHash).param(id).update();
    }

    @Override
    public void updateStatus(long id, String status) {
        jdbc.sql("UPDATE platform_user SET status = ?, updated_at = now() WHERE id = ?")
                .param(status).param(id).update();
    }

    @Override
    public boolean disableUnlessLastEnabled(long id) {
        int updated = jdbc.sql("UPDATE platform_user SET status = 'DISABLED', updated_at = now() "
                        + "WHERE id = ? AND status = 'ENABLED' "
                        + "AND (SELECT COUNT(*) FROM platform_user WHERE status = 'ENABLED') > 1")
                .param(id).update();
        return updated > 0;
    }

    private static PlatformUser map(ResultSet rs, int rowNum) throws SQLException {
        return new PlatformUser(
                rs.getLong("id"),
                rs.getString("username"),
                rs.getString("password_hash"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()
        );
    }
}
