-- AI 网关平台初始化 DDL（对应详细设计 §4.2）
-- ============ app / app_agent ============
CREATE TABLE app (
    app_id             VARCHAR(64)  PRIMARY KEY,
    secret_enc         TEXT         NOT NULL,
    name               VARCHAR(128) NOT NULL,
    status             VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
                       CHECK (status IN ('ENABLED', 'DISABLED')),
    ip_whitelist       JSONB        NOT NULL DEFAULT '[]'::jsonb,
    quota_daily_tokens BIGINT,
    redirect_uris      JSONB        NOT NULL DEFAULT '[]'::jsonb,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at         TIMESTAMPTZ
);

-- ============ model_config ============
CREATE TABLE model_config (
    id                  BIGSERIAL    PRIMARY KEY,
    provider            VARCHAR(32)  NOT NULL,
    base_url            VARCHAR(512) NOT NULL,
    api_key_enc         TEXT         NOT NULL,
    model_name          VARCHAR(128) NOT NULL,
    enabled             BOOLEAN      NOT NULL DEFAULT TRUE,
    timeout_ms          INTEGER      NOT NULL DEFAULT 60000 CHECK (timeout_ms > 0),
    connect_timeout_ms  INTEGER      NOT NULL DEFAULT 5000  CHECK (connect_timeout_ms > 0),
    context_window      INTEGER      NOT NULL DEFAULT 128000 CHECK (context_window > 0),
    max_output_tokens   INTEGER      NOT NULL DEFAULT 4096   CHECK (max_output_tokens > 0),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at          TIMESTAMPTZ,
    CONSTRAINT ck_model_context CHECK (context_window > max_output_tokens)
);

-- ============ agent ============
CREATE TABLE agent (
    id                    BIGSERIAL    PRIMARY KEY,
    name                  VARCHAR(128) NOT NULL,
    system_prompt         TEXT         NOT NULL DEFAULT '',
    model_id              BIGINT       NOT NULL REFERENCES model_config (id),
    tool_ids              JSONB        NOT NULL DEFAULT '[]'::jsonb,
    memory_enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    status                VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
                          CHECK (status IN ('ENABLED', 'DISABLED')),
    max_tool_rounds       INTEGER      NOT NULL DEFAULT 5 CHECK (max_tool_rounds BETWEEN 1 AND 20),
    max_history_messages  INTEGER      NOT NULL DEFAULT 20 CHECK (max_history_messages >= 1),
    max_history_tokens    INTEGER      NOT NULL DEFAULT 8192 CHECK (max_history_tokens >= 1),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at            TIMESTAMPTZ
);

CREATE TABLE app_agent (
    id         BIGSERIAL   PRIMARY KEY,
    app_id     VARCHAR(64) NOT NULL REFERENCES app (app_id),
    agent_id   BIGINT      NOT NULL REFERENCES agent (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_app_agent UNIQUE (app_id, agent_id)
);

-- ============ tool_registry ============
CREATE TABLE tool_registry (
    tool_name        VARCHAR(128) PRIMARY KEY,
    description      TEXT         NOT NULL,
    method_signature VARCHAR(512) NOT NULL,
    param_schema     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    bean_name        VARCHAR(128) NOT NULL,
    method_name      VARCHAR(128) NOT NULL,
    available        BOOLEAN      NOT NULL DEFAULT TRUE,
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- ============ conversation / message ============
CREATE TABLE conversation (
    id              BIGSERIAL    PRIMARY KEY,
    app_id          VARCHAR(64)  NOT NULL REFERENCES app (app_id),
    open_id         VARCHAR(128) NOT NULL,
    agent_id        BIGINT       NOT NULL REFERENCES agent (id),
    conversation_id VARCHAR(64)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_conversation_app_cid UNIQUE (app_id, conversation_id)
);
CREATE INDEX idx_conversation_updated_at ON conversation (updated_at);

CREATE TABLE message (
    id                BIGSERIAL    PRIMARY KEY,
    conversation_pk   BIGINT       NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    request_id        VARCHAR(64),
    role              VARCHAR(16)  NOT NULL CHECK (role IN ('user', 'assistant', 'tool')),
    content           TEXT,                     -- 完整 raw 内容（tool ≤ 1 MiB），仅供管理/审计/追溯；历史读取不 SELECT 本列
    model_content     TEXT,                     -- 送入模型的内容视图（tool 为 ≤ max-fill-chars 的截断结果；user/assistant 同 content 截断），历史加载只读本列
    tool_calls        JSONB,
    tool_call_id      VARCHAR(128),
    token_count       INTEGER      NOT NULL DEFAULT 0 CHECK (token_count >= 0),
    history_eligible  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_message_conv_id  ON message (conversation_pk, id);
CREATE INDEX idx_message_conv_req ON message (conversation_pk, request_id);
CREATE INDEX idx_message_created_at ON message (created_at);   -- 保留期清理（§4.5）用，避免全表扫描

-- ============ invoke_log / tool_invoke_log ============
CREATE TABLE invoke_log (
    invocation_id           VARCHAR(32)  PRIMARY KEY,
    app_id                  VARCHAR(64)  NOT NULL,
    open_id                 VARCHAR(128) NOT NULL,
    agent_id                BIGINT       NOT NULL,
    model_id                BIGINT       NOT NULL,
    request_id              VARCHAR(64),
    token_in                INTEGER      NOT NULL DEFAULT 0,
    token_out               INTEGER      NOT NULL DEFAULT 0,
    token_estimated         BOOLEAN      NOT NULL DEFAULT FALSE,
    token_estimator_version VARCHAR(32),
    latency_ms              BIGINT       NOT NULL,
    status                  VARCHAR(16)  NOT NULL
                            CHECK (status IN ('SUCCESS', 'FAILED', 'CANCELLED', 'TIMEOUT')),
    error_code              VARCHAR(32),
    error_msg               TEXT,
    tool_rounds             INTEGER      NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_invoke_app_created    ON invoke_log (app_id, created_at);
CREATE INDEX idx_invoke_app_request    ON invoke_log (app_id, request_id);
CREATE INDEX idx_invoke_app_open_time  ON invoke_log (app_id, open_id, created_at);
CREATE INDEX idx_invoke_app_agent_time ON invoke_log (app_id, agent_id, created_at);
CREATE INDEX idx_invoke_created_at     ON invoke_log (created_at);   -- 全局保留期清理用（复合索引前导 app_id 不可用）

CREATE TABLE tool_invoke_log (
    id              BIGSERIAL    PRIMARY KEY,
    invocation_id   VARCHAR(32)  NOT NULL,
    call_seq        INTEGER      NOT NULL CHECK (call_seq > 0),   -- 本次 invocation 内工具调用序号（1 起，含 INVALID/REJECTED），审计唯一键；不依赖模型 call_id 唯一
    app_id          VARCHAR(64)  NOT NULL,
    open_id         VARCHAR(128) NOT NULL,
    agent_id        BIGINT       NOT NULL,
    conversation_pk BIGINT,
    conversation_id VARCHAR(64),
    request_id      VARCHAR(64),
    call_id         VARCHAR(128) NOT NULL,                        -- 模型原始 tool_call id（按 128 截断），仅展示/关联模型消息
    tool_name       VARCHAR(128) NOT NULL,
    arguments       JSONB,
    result          TEXT,
    latency_ms      BIGINT,
    status          VARCHAR(16)  NOT NULL
                    CHECK (status IN ('STARTED', 'SUCCESS', 'ERROR', 'TIMEOUT',
                                      'CANCELLED', 'REJECTED', 'INVALID', 'RESULT_TOO_LARGE')),
    error_msg       TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- 每个 (invocation_id, call_seq) 只能有一条终态行（STARTED 之外）；不依赖模型 call_id 唯一性
-- 模型可能在不同轮返回重复 call_id，或被截断到 128 字符后碰撞，因此用内部 call_seq 作为审计键
CREATE UNIQUE INDEX ux_tool_log_terminal
    ON tool_invoke_log (invocation_id, call_seq)
    WHERE status <> 'STARTED';
CREATE INDEX idx_tool_log_app_time   ON tool_invoke_log (app_id, created_at);
CREATE INDEX idx_tool_log_conv_time  ON tool_invoke_log (conversation_pk, created_at);
CREATE INDEX idx_tool_log_invocation ON tool_invoke_log (invocation_id, call_seq);
CREATE INDEX idx_tool_log_created_at ON tool_invoke_log (created_at);  -- 全局保留期清理用

-- ============ platform_user / sso_ticket ============
CREATE TABLE platform_user (
    id            BIGSERIAL    PRIMARY KEY,
    username      VARCHAR(128) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    status        VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
                  CHECK (status IN ('ENABLED', 'DISABLED')),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sso_ticket (
    ticket_hash VARCHAR(64)  PRIMARY KEY,
    app_id      VARCHAR(64)  NOT NULL REFERENCES app (app_id),
    user_id     BIGINT       NOT NULL REFERENCES platform_user (id),
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_sso_ticket_expires ON sso_ticket (expires_at);
CREATE INDEX idx_sso_ticket_app     ON sso_ticket (app_id);

-- ============ idempotency_record ============
CREATE TABLE idempotency_record (
    app_id           VARCHAR(64)  NOT NULL REFERENCES app (app_id),
    request_id       VARCHAR(64)  NOT NULL,
    request_hash     VARCHAR(64)  NOT NULL,
    open_id          VARCHAR(128) NOT NULL,
    agent_id         BIGINT       NOT NULL,
    attempt_id       BIGINT       NOT NULL DEFAULT 1,
    conversation_pk  BIGINT,
    conversation_id  VARCHAR(64),
    user_message_id  BIGINT,
    status           VARCHAR(16)  NOT NULL
                     CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'FAILED')),
    tool_invoked     BOOLEAN      NOT NULL DEFAULT FALSE,
    response_json    JSONB,
    lease_expires_at TIMESTAMPTZ  NOT NULL,
    expires_at       TIMESTAMPTZ  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (app_id, request_id)
);
CREATE INDEX idx_idem_expires ON idempotency_record (expires_at);
CREATE INDEX idx_idem_lease   ON idempotency_record (lease_expires_at);

-- ============ admin_audit_log ============
CREATE TABLE admin_audit_log (
    id             BIGSERIAL    PRIMARY KEY,
    operator       VARCHAR(128) NOT NULL,
    source_ip      VARCHAR(64)  NOT NULL,
    action         VARCHAR(64)  NOT NULL,
    resource_type  VARCHAR(32)  NOT NULL,
    resource_id    VARCHAR(128),
    before_summary JSONB,
    after_summary  JSONB,
    result         VARCHAR(16)  NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_admin_audit_created  ON admin_audit_log (created_at);
CREATE INDEX idx_admin_audit_resource ON admin_audit_log (resource_type, resource_id);
