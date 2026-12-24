package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.AdminAuditEntry;

/** admin_audit_log 仓储端口。 */
public interface AdminAuditRepository {

    void insert(AdminAuditEntry entry);
}
