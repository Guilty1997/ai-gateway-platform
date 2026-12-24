package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.AdminAuditEntry;
import com.aigw.gateway.core.port.out.AdminAuditRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.SQLException;

/** admin_audit_log 的 JDBC 实现。 */
@Repository
public class JdbcAdminAuditRepository implements AdminAuditRepository {

    private final JdbcClient jdbc;

    public JdbcAdminAuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(AdminAuditEntry entry) {
        try {
            jdbc.sql("INSERT INTO admin_audit_log "
                            + "(operator, source_ip, action, resource_type, resource_id, "
                            + "before_summary, after_summary, result) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
                    .param(entry.operator())
                    .param(entry.sourceIp())
                    .param(entry.action())
                    .param(entry.resourceType())
                    .param(entry.resourceId())
                    .param(JdbcJson.jsonb(entry.beforeSummary()))
                    .param(JdbcJson.jsonb(entry.afterSummary()))
                    .param(entry.result())
                    .update();
        } catch (SQLException e) {
            throw new IllegalStateException("failed to serialize audit summary", e);
        }
    }
}
