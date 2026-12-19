package com.aigw.gateway.core.model;

/** 工具调用终态状态（对应 tool_invoke_log.status；STARTED 仅用于两段式审计首行）。 */
public enum ToolExecutionStatus {
    STARTED,
    SUCCESS,
    ERROR,
    TIMEOUT,
    CANCELLED,
    REJECTED,
    INVALID,
    RESULT_TOO_LARGE
}
