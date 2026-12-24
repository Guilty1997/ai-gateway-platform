package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.port.out.SsoTicketRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

/** sso_ticket 的 JDBC 实现，消费条件固定带 app_id 与数据库权威时间。 */
@Repository
public class JdbcSsoTicketRepository implements SsoTicketRepository {

    private final JdbcClient jdbc;

    public JdbcSsoTicketRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(String ticketHash, String appId, long userId, Instant expiresAt) {
        jdbc.sql("INSERT INTO sso_ticket (ticket_hash, app_id, user_id, expires_at) VALUES (?, ?, ?, ?)")
                .param(ticketHash)
                .param(appId)
                .param(userId)
                .param(Timestamp.from(expiresAt))
                .update();
    }

    @Override
    public Optional<Long> consumeAndReturnUserId(String ticketHash, String appId) {
        return jdbc.sql("UPDATE sso_ticket SET used_at = now() "
                        + "WHERE ticket_hash = ? AND app_id = ? AND used_at IS NULL AND expires_at > now() "
                        + "RETURNING user_id")
                .param(ticketHash)
                .param(appId)
                .query((rs, rowNum) -> rs.getLong(1))
                .optional();
    }
}
