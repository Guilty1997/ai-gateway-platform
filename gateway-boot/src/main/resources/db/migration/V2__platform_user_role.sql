ALTER TABLE platform_user ADD COLUMN role VARCHAR(16);
UPDATE platform_user SET role = 'ADMIN' WHERE role IS NULL; -- 存量账号均为管理员（SSO 尚未实现）
ALTER TABLE platform_user ALTER COLUMN role SET NOT NULL;
ALTER TABLE platform_user ADD CONSTRAINT ck_platform_user_role CHECK (role IN ('ADMIN','USER'));
ALTER TABLE platform_user ADD COLUMN password_changed_at TIMESTAMPTZ;
CREATE INDEX idx_platform_user_role_status ON platform_user (role, status);
