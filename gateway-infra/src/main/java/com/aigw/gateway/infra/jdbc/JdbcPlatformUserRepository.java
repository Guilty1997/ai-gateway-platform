package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** platform_user 的 JDBC 实现。 */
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
