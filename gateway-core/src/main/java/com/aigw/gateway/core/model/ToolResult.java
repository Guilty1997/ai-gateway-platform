package com.aigw.gateway.core.model;

/**
 * 工具执行结果双视图：
 * rawContent（≤1MiB，落库 content/审计）与 fillContent（≤max-fill-chars，回填模型/SSE）。
 * 非成功终态（ERROR/TIMEOUT/RESULT_TOO_LARGE/CANCELLED）两者均为非空错误文本。
 */
public record ToolResult(ToolExecutionStatus status, String rawContent, String fillContent, String errorText) {

    public static ToolResult success(String rawContent, String fillContent) {
        return new ToolResult(ToolExecutionStatus.SUCCESS, rawContent, fillContent, null);
    }

    public static ToolResult failure(ToolExecutionStatus status, String errorText) {
        String text = errorText == null ? "" : errorText;
        return new ToolResult(status, text, text, text);
    }

    public boolean isSuccess() {
        return status == ToolExecutionStatus.SUCCESS;
    }
}
