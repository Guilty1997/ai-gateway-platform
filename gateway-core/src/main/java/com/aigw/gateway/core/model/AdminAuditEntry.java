package com.aigw.gateway.core.model;

/** admin_audit_log 写入项；before/after 已由服务层脱敏并序列化。 */
public record AdminAuditEntry(
        String operator,
        String sourceIp,
        String action,
        String resourceType,
        String resourceId,
        String beforeSummary,
        String afterSummary,
        String result
) {
}
