package com.aigw.gateway.core.metrics;

/**
 * 指标名称常量（Micrometer，{@code gateway_} 前缀）。
 *
 * <p>名称是监控查询契约的一部分，改名或改标签会让现有看板与告警规则静默失效。
 */
public final class MetricsNames {

    public static final String CHAT_REQUESTS = "gateway_chat_requests_total";
    public static final String CHAT_LATENCY = "gateway_chat_latency_seconds";
    public static final String MODEL_TOKENS = "gateway_model_tokens_total";
    public static final String INVOKE_ERRORS = "gateway_invoke_errors_total";
    public static final String RATE_LIMITED = "gateway_rate_limited_total";
    public static final String SSE_ACTIVE = "gateway_sse_active";
    public static final String SSE_QUEUE_BYTES = "gateway_sse_queue_bytes";
    public static final String SSE_SLOW_CLIENT = "gateway_sse_slow_client_total";
    public static final String EXECUTION_SUBMIT_REJECTED = "gateway_execution_submit_rejected_total";
    public static final String EXECUTION_BUILD_FAILURE = "gateway_execution_build_failure_total";
    public static final String NONCE_CACHE_SIZE = "gateway_nonce_cache_size";
    public static final String NONCE_PERMITS_AVAILABLE = "gateway_nonce_permits_available";
    public static final String NONCE_CAPACITY_REJECTED = "gateway_nonce_capacity_rejected_total";
    public static final String TOOL_POOL_ACTIVE = "gateway_tool_pool_active";
    public static final String TOOL_POOL_QUEUE = "gateway_tool_pool_queue";
    public static final String TOOL_POOL_REJECTED = "gateway_tool_pool_rejected_total";
    public static final String TOOL_ADMISSION_AVAILABLE = "gateway_tool_admission_available";
    public static final String TOOL_POOL_UNEXPECTED_REJECT = "gateway_tool_pool_unexpected_reject_total";
    public static final String TOOL_INVOCATIONS = "gateway_tool_invocations_total";
    public static final String TOOL_LATENCY = "gateway_tool_latency_seconds";
    public static final String MODEL_CLIENT_LEASES = "gateway_model_client_leases";
    public static final String MODEL_CLIENT_FORCE_CLOSED = "gateway_model_client_force_closed_total";
    public static final String IDEMPOTENCY_DECISIONS = "gateway_idempotency_decisions_total";
    public static final String RETENTION_CLEANUP_ROWS = "gateway_retention_cleanup_rows_total";
    public static final String ADMIN_AUDIT_FAILURES = "gateway_admin_audit_failures_total";
    public static final String APP_USER_ADMISSION_REJECTED = "gateway_app_user_admission_rejected_total";
    public static final String APP_USER_PASSTHROUGH = "gateway_app_user_passthrough_total";
    public static final String APP_USER_SYNC_REQUESTS = "gateway_app_user_sync_requests_total";
    public static final String APP_USER_SYNC_USERS = "gateway_app_user_sync_users_total";
    public static final String ADMIN_AUTH_REJECTED = "gateway_admin_auth_rejected_total";

    private MetricsNames() {
    }
}
