package com.aigw.gateway.boot.db;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 无数据库环境下的迁移脚本契约校验；真实 Flyway 执行由启用 PostgreSQL 的环境验证。 */
class MigrationScriptsTest {

    @Test
    void v1RemainsBaselineWithoutExt01Columns() throws IOException {
        String v1 = resource("db/migration/V1__init.sql");
        assertFalse(v1.contains("ADD COLUMN role"));
        assertFalse(v1.contains("user_auth_mode"));
        assertFalse(v1.contains("CREATE TABLE app_user"));
    }

    @Test
    void v2BackfillsPlatformRolesAndPasswordTimestamp() throws IOException {
        String v2 = resource("db/migration/V2__platform_user_role.sql");
        assertTrue(v2.contains("ALTER TABLE platform_user ADD COLUMN role VARCHAR(16)"));
        assertTrue(v2.contains("UPDATE platform_user SET role = 'ADMIN' WHERE role IS NULL"));
        assertTrue(v2.contains("ALTER TABLE platform_user ALTER COLUMN role SET NOT NULL"));
        assertTrue(v2.contains("CHECK (role IN ('ADMIN','USER'))"));
        assertTrue(v2.contains("ADD COLUMN password_changed_at TIMESTAMPTZ"));
        assertTrue(v2.contains("CREATE INDEX idx_platform_user_role_status ON platform_user (role, status)"));
    }

    @Test
    void v3AddsAppUserModeAndRegistryTable() throws IOException {
        String v3 = resource("db/migration/V3__app_user.sql");
        assertTrue(v3.contains("ADD COLUMN user_auth_mode VARCHAR(16) NOT NULL DEFAULT 'ENFORCED'"));
        assertTrue(v3.contains("CHECK (user_auth_mode IN ('ENFORCED', 'PASSTHROUGH'))"));
        assertTrue(v3.contains("CREATE TABLE app_user"));
        assertTrue(v3.contains("UNIQUE (app_id, open_id)"));
        assertTrue(v3.contains("CREATE INDEX idx_app_user_app_status ON app_user (app_id, status)"));
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = MigrationScriptsTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, "missing migration resource: " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
