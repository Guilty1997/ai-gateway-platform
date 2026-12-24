ALTER TABLE app ADD COLUMN user_auth_mode VARCHAR(16) NOT NULL DEFAULT 'ENFORCED'
    CHECK (user_auth_mode IN ('ENFORCED', 'PASSTHROUGH'));
CREATE TABLE app_user (
    id              BIGSERIAL    PRIMARY KEY,
    app_id          VARCHAR(64)  NOT NULL REFERENCES app (app_id),
    open_id         VARCHAR(128) NOT NULL,
    display_name    VARCHAR(128),
    status          VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
                    CHECK (status IN ('ENABLED', 'DISABLED')),
    platform_user_id BIGINT      REFERENCES platform_user (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (app_id, open_id)
);
CREATE INDEX idx_app_user_app_status ON app_user (app_id, status);
